package com.clouddoc.enrichment;

import com.clouddoc.contracts.events.ExpenseEnrichmentRequestedEvent;
import com.clouddoc.contracts.events.ExpenseEnrichmentRequestedEvent.ExpenseSourceData;
import com.clouddoc.contracts.events.ExpenseEnrichmentStatusChangedEvent;
import com.clouddoc.contracts.events.ExpenseCategory;
import com.clouddoc.enrichment.clients.ExpenseEnricher;
import com.clouddoc.enrichment.dto.ExpenseEnrichmentSuggestion;
import com.clouddoc.enrichment.entities.ExpenseEnrichmentStatus;
import com.clouddoc.enrichment.entities.ExpenseEnrichmentStatusOutboxEvent;
import com.clouddoc.enrichment.messaging.ExpenseEnrichmentStatusMessageSender;
import com.clouddoc.enrichment.repositories.ExpenseEnrichmentRepository;
import com.clouddoc.enrichment.repositories.ExpenseEnrichmentStatusOutboxEventRepository;
import com.clouddoc.enrichment.services.ExpenseEnrichmentService;
import com.clouddoc.enrichment.services.ExpenseEnrichmentStatusOutboxPublisher;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(ExpenseEnrichmentApplicationTests.TestEnricherConfiguration.class)
class ExpenseEnrichmentApplicationTests {

    @Autowired
    private ExpenseEnrichmentService enrichmentService;

    @Autowired
    private ExpenseEnrichmentRepository enrichmentRepository;

    @Autowired
    private ExpenseEnrichmentStatusOutboxEventRepository statusOutboxRepository;

    @Autowired
    private ExpenseEnrichmentStatusOutboxPublisher statusOutboxPublisher;

    @Autowired
    private FakeExpenseEnrichmentStatusMessageSender fakeStatusMessageSender;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private FakeExpenseEnricher fakeExpenseEnricher;

    @Autowired
    private MockMvc mockMvc;

    @BeforeEach
    void clearEnrichments() {
        statusOutboxRepository.deleteAll();
        enrichmentRepository.deleteAll();
        fakeExpenseEnricher.clear();
        fakeStatusMessageSender.clear();
    }

    @Test
    void handlesDuplicateEventsOnceAndReturnsSeparateSuggestionToCompanyMembers() throws Exception {
        UUID companyId = UUID.randomUUID();
        UUID documentId = UUID.randomUUID();
        UUID resultId = UUID.randomUUID();
        ExpenseEnrichmentRequestedEvent event = new ExpenseEnrichmentRequestedEvent(
                ExpenseEnrichmentRequestedEvent.EXPENSE_ENRICHMENT_REQUESTED,
                UUID.randomUUID(),
                resultId,
                UUID.randomUUID(),
                documentId,
                companyId,
                new ExpenseSourceData("Acme Ltd", List.of("Cloud storage")),
                Instant.now());

        enrichmentService.handle(event, "test-bedrock-model");
        enrichmentService.handle(event, "test-bedrock-model");

        assertEquals(1, fakeExpenseEnricher.calls());
        assertEquals(1, enrichmentRepository.count());
        assertEquals(1, statusOutboxRepository.count());
        ExpenseEnrichmentStatusOutboxEvent outboxEvent = statusOutboxRepository.findAll().get(0);
        ExpenseEnrichmentStatusChangedEvent changedEvent = objectMapper.readValue(
                outboxEvent.getPayload(),
                ExpenseEnrichmentStatusChangedEvent.class);
        assertEquals(ExpenseEnrichmentStatusChangedEvent.COMPLETED, changedEvent.status());
        assertEquals(resultId, changedEvent.resultId());
        assertEquals(ExpenseEnrichmentStatus.COMPLETED,
                enrichmentRepository.findAll().get(0).getStatus());
        assertTrue(statusOutboxPublisher.publishNext());
        assertEquals(1, fakeStatusMessageSender.messages().size());
        mockMvc.perform(get(enrichmentPath(companyId, documentId))
                        .with(companyToken(companyId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resultId").value(resultId.toString()))
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.category").value("SOFTWARE"))
                .andExpect(jsonPath("$.normalizedVendor").value("Acme"))
                .andExpect(jsonPath("$.summary").value("Cloud storage subscription"));
    }

    @Test
    void rejectsCrossCompanyEnrichmentReads() throws Exception {
        UUID companyId = UUID.randomUUID();
        UUID otherCompanyId = UUID.randomUUID();
        UUID documentId = UUID.randomUUID();
        ExpenseEnrichmentRequestedEvent event = new ExpenseEnrichmentRequestedEvent(
                ExpenseEnrichmentRequestedEvent.EXPENSE_ENRICHMENT_REQUESTED,
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                documentId,
                companyId,
                new ExpenseSourceData("Acme Ltd", List.of()),
                Instant.now());
        enrichmentService.handle(event, "test-bedrock-model");

        mockMvc.perform(get(enrichmentPath(otherCompanyId, documentId))
                        .with(companyToken(companyId)))
                .andExpect(status().isForbidden());
    }

    @Test
    void rejectsMalformedEnrichmentEvents() {
        ExpenseEnrichmentRequestedEvent event = new ExpenseEnrichmentRequestedEvent(
                "UNSUPPORTED",
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                new ExpenseSourceData(null, List.of()),
                Instant.now());
        assertThrows(IllegalArgumentException.class, () -> enrichmentService.handle(event, "test-model"));
        assertEquals(0, enrichmentRepository.count());
    }

    @Test
    void recordsFinalBedrockFailureAsNonBlockingOutcome() throws Exception {
        ExpenseEnrichmentRequestedEvent event = new ExpenseEnrichmentRequestedEvent(
                ExpenseEnrichmentRequestedEvent.EXPENSE_ENRICHMENT_REQUESTED,
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                new ExpenseSourceData("Acme Ltd", List.of()),
                Instant.now());

        enrichmentService.markFailed(event, "test-model");

        assertEquals(ExpenseEnrichmentStatus.FAILED, enrichmentRepository.findAll().get(0).getStatus());
        ExpenseEnrichmentStatusChangedEvent statusEvent = objectMapper.readValue(
                statusOutboxRepository.findAll().get(0).getPayload(),
                ExpenseEnrichmentStatusChangedEvent.class);
        assertEquals(ExpenseEnrichmentStatusChangedEvent.FAILED, statusEvent.status());
        assertEquals(null, statusEvent.category());
    }

    private String enrichmentPath(UUID companyId, UUID documentId) {
        return "/api/v1/companies/" + companyId + "/documents/" + documentId + "/enrichment";
    }

    private org.springframework.test.web.servlet.request.RequestPostProcessor companyToken(UUID companyId) {
        return jwt().jwt(token -> token
                .subject("test-user")
                .claim("memberships", List.of(Map.of(
                        "companyId", companyId.toString(),
                        "role", "EMPLOYEE"))));
    }

    @TestConfiguration
    static class TestEnricherConfiguration {

        @Bean
        FakeExpenseEnricher fakeExpenseEnricher() {
            return new FakeExpenseEnricher();
        }

        @Bean
        FakeExpenseEnrichmentStatusMessageSender fakeExpenseEnrichmentStatusMessageSender() {
            return new FakeExpenseEnrichmentStatusMessageSender();
        }
    }

    static class FakeExpenseEnrichmentStatusMessageSender implements ExpenseEnrichmentStatusMessageSender {

        private final java.util.List<String> messages = new java.util.concurrent.CopyOnWriteArrayList<>();

        @Override
        public void send(String messageBody) {
            messages.add(messageBody);
        }

        void clear() {
            messages.clear();
        }

        java.util.List<String> messages() {
            return java.util.List.copyOf(messages);
        }
    }

    static class FakeExpenseEnricher implements ExpenseEnricher {

        private final AtomicInteger callCount = new AtomicInteger();

        @Override
        public ExpenseEnrichmentSuggestion enrich(ExpenseSourceData sourceData) {
            callCount.incrementAndGet();
            return new ExpenseEnrichmentSuggestion(
                    ExpenseCategory.SOFTWARE,
                    "Acme",
                    "Cloud storage subscription");
        }

        int calls() {
            return callCount.get();
        }

        void clear() {
            callCount.set(0);
        }
    }
}
