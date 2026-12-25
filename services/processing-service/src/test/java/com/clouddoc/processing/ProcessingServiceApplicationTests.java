package com.clouddoc.processing;

import com.clouddoc.contracts.events.DocumentUploadedEvent;
import com.clouddoc.contracts.events.ExpenseEnrichmentRequestedEvent;
import com.clouddoc.contracts.events.ExpenseEnrichmentStatusChangedEvent;
import com.clouddoc.contracts.events.ProcessingStatusChangedEvent;
import com.clouddoc.processing.clients.TextractExpenseAnalysisClient;
import com.clouddoc.processing.dto.TextractAnalysisSnapshot;
import com.clouddoc.processing.dto.TextractCompletionNotification;
import com.clouddoc.processing.entities.ExpenseExtractionResult;
import com.clouddoc.processing.entities.ExpenseEnrichmentOutboxEvent;
import com.clouddoc.processing.entities.EnrichmentStatus;
import com.clouddoc.processing.entities.ProcessingJob;
import com.clouddoc.processing.entities.ProcessingJobStatus;
import com.clouddoc.processing.entities.ProcessingStatusOutboxEvent;
import com.clouddoc.processing.entities.TextractResultStatus;
import com.clouddoc.processing.entities.TextractSubmissionStatus;
import com.clouddoc.processing.entities.ValidationStatus;
import com.clouddoc.processing.handlers.DocumentUploadedEventHandler;
import com.clouddoc.processing.handlers.TextractCompletionHandler;
import com.clouddoc.processing.repositories.ExpenseExtractionResultRepository;
import com.clouddoc.processing.repositories.ExpenseEnrichmentOutboxEventRepository;
import com.clouddoc.processing.repositories.ExpenseReviewAuditEventRepository;
import com.clouddoc.processing.repositories.ProcessingJobRepository;
import com.clouddoc.processing.repositories.ProcessingStatusOutboxEventRepository;
import com.clouddoc.processing.messaging.ProcessingStatusMessageSender;
import com.clouddoc.processing.messaging.ExpenseEnrichmentMessageSender;
import com.clouddoc.processing.services.ProcessingStatusOutboxPublisher;
import com.clouddoc.processing.services.ExpenseEnrichmentOutboxPublisher;
import com.clouddoc.processing.services.ExpenseEnrichmentOutcomeService;
import com.clouddoc.processing.services.ProcessingStatusService;
import com.clouddoc.processing.services.TextractJobDispatcher;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(ProcessingServiceApplicationTests.TestTextractConfiguration.class)
class ProcessingServiceApplicationTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private DocumentUploadedEventHandler eventHandler;

    @Autowired
    private ProcessingJobRepository processingJobRepository;

    @Autowired
    private ExpenseExtractionResultRepository extractionResultRepository;

    @Autowired
    private ExpenseEnrichmentOutboxEventRepository enrichmentOutboxEventRepository;

    @Autowired
    private ExpenseReviewAuditEventRepository reviewAuditEventRepository;

    @Autowired
    private ProcessingStatusOutboxEventRepository statusOutboxEventRepository;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private TextractJobDispatcher textractJobDispatcher;

    @Autowired
    private FakeTextractExpenseAnalysisClient fakeTextractExpenseAnalysisClient;

    @Autowired
    private TextractCompletionHandler textractCompletionHandler;

    @Autowired
    private ProcessingStatusService processingStatusService;

    @Autowired
    private ProcessingStatusOutboxPublisher statusOutboxPublisher;

    @Autowired
    private FakeProcessingStatusMessageSender fakeProcessingStatusMessageSender;

    @Autowired
    private ExpenseEnrichmentOutboxPublisher enrichmentOutboxPublisher;

    @Autowired
    private ExpenseEnrichmentOutcomeService enrichmentOutcomeService;

    @Autowired
    private FakeExpenseEnrichmentMessageSender fakeExpenseEnrichmentMessageSender;

    @BeforeEach
    void clearProcessingJobs() {
        enrichmentOutboxEventRepository.deleteAll();
        statusOutboxEventRepository.deleteAll();
        reviewAuditEventRepository.deleteAll();
        extractionResultRepository.deleteAll();
        processingJobRepository.deleteAll();
        fakeTextractExpenseAnalysisClient.clear();
        fakeProcessingStatusMessageSender.clear();
        fakeExpenseEnrichmentMessageSender.clear();
    }

    @Test
    void companyAnalyticsReturnsCountsAndCurrencySeparatedExpenseMetricsForRequestedWindow() throws Exception {
        UUID companyId = UUID.randomUUID();
        createCompletedResult(companyId, validInvoiceSnapshot("2024-01-02", "USD"));
        createCompletedResult(companyId, validInvoiceSnapshot("2024-01-03", "EUR", "INV-002"));
        createCompletedResult(companyId, validInvoiceSnapshot("not-a-date"));

        ProcessingJob failedJob = submittedJob(companyId);
        textractCompletionHandler.handle(notification(failedJob, "FAILED", "Textract failed"));

        LocalDate today = LocalDate.now(java.time.ZoneOffset.UTC);
        LocalDate from = today.withDayOfMonth(1).minusMonths(11);
        mockMvc.perform(get(analyticsPath(companyId))
                        .param("from", from.toString())
                        .param("to", today.toString())
                        .with(companyToken(companyId, "COMPANY_ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalUploadedDocuments").value(4))
                .andExpect(jsonPath("$.successfullyProcessedDocuments").value(2))
                .andExpect(jsonPath("$.documentsRequiringReview").value(1))
                .andExpect(jsonPath("$.failedProcessingJobs").value(1))
                .andExpect(jsonPath("$.recordedExpenseCount").value(2))
                .andExpect(jsonPath("$.totalRecordedExpenses[0].currency").value("EUR"))
                .andExpect(jsonPath("$.totalRecordedExpenses[0].amount").value(100.00))
                .andExpect(jsonPath("$.totalRecordedExpenses[1].currency").value("USD"))
                .andExpect(jsonPath("$.totalRecordedExpenses[1].amount").value(100.00))
                .andExpect(jsonPath("$.expensesByCategory[0].category").value("OTHER"))
                .andExpect(jsonPath("$.expensesByCategory[0].expenseCount").value(2))
                .andExpect(jsonPath("$.monthlyExpenseTrends.length()").value(2))
                .andExpect(jsonPath("$.averageProcessingTimeSeconds").isNumber());
    }

    @Test
    void analyticsRejectsAnInvertedDateRange() throws Exception {
        UUID companyId = UUID.randomUUID();
        mockMvc.perform(get(analyticsPath(companyId))
                        .param("from", "2026-02-01")
                        .param("to", "2026-01-01")
                        .with(companyToken(companyId, "EMPLOYEE")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void companyAnalyticsDefaultsToTheTrailingTwelveMonths() throws Exception {
        UUID companyId = UUID.randomUUID();
        LocalDate today = LocalDate.now(java.time.ZoneOffset.UTC);

        mockMvc.perform(get(analyticsPath(companyId))
                        .with(companyToken(companyId, "COMPANY_ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.from").value(today.minusMonths(12).toString()))
                .andExpect(jsonPath("$.to").value(today.toString()));
    }

    private ProcessingJob createCompletedResult(UUID companyId, TextractAnalysisSnapshot snapshot) {
        ProcessingJob job = submittedJob(companyId);
        fakeTextractExpenseAnalysisClient.setSnapshot(snapshot);
        textractCompletionHandler.handle(notification(job, "SUCCEEDED", null));
        completeEnrichment(job, ExpenseEnrichmentStatusChangedEvent.COMPLETED, "OTHER");
        return processingJobRepository.findById(job.getId()).orElseThrow();
    }

    private void completeEnrichment(ProcessingJob job, String outcome, String category) {
        try {
            enrichmentOutcomeService.handle(statusEventFor(job, outcome, category));
        } catch (Exception exception) {
            throw new IllegalStateException("Could not simulate enrichment outcome", exception);
        }
    }

    private ExpenseEnrichmentStatusChangedEvent statusEventFor(
            ProcessingJob job,
            String outcome,
            String category
    ) throws Exception {
        ExpenseEnrichmentOutboxEvent requestOutbox = enrichmentOutboxEventRepository.findAll().stream()
                .filter(event -> event.getProcessingJobId().equals(job.getId()))
                .findFirst()
                .orElseThrow();
        ExpenseEnrichmentRequestedEvent request = objectMapper.readValue(
                requestOutbox.getPayload(),
                ExpenseEnrichmentRequestedEvent.class);
        return new ExpenseEnrichmentStatusChangedEvent(
                ExpenseEnrichmentStatusChangedEvent.EXPENSE_ENRICHMENT_STATUS_CHANGED,
                UUID.randomUUID(),
                request.eventId(),
                request.resultId(),
                request.processingJobId(),
                request.documentId(),
                request.companyId(),
                outcome,
                category,
                Instant.now());
    }

    private ProcessingJob createEnrichmentPendingJob(UUID companyId, TextractAnalysisSnapshot snapshot) {
        ProcessingJob job = submittedJob(companyId);
        fakeTextractExpenseAnalysisClient.setSnapshot(snapshot);
        textractCompletionHandler.handle(notification(job, "SUCCEEDED", null));
        return processingJobRepository.findById(job.getId()).orElseThrow();
    }

    private TextractAnalysisSnapshot validInvoiceSnapshot() {
        return validInvoiceSnapshot("2024-01-02");
    }

    private TextractAnalysisSnapshot validInvoiceSnapshot(String date) {
        return validInvoiceSnapshot(date, "USD");
    }

    private TextractAnalysisSnapshot validInvoiceSnapshot(String date, String currency) {
        return validInvoiceSnapshot(date, currency, "INV-001");
    }

    private TextractAnalysisSnapshot validInvoiceSnapshot(String date, String currency, String invoiceNumber) {
        return new TextractAnalysisSnapshot(
                "1.0",
                1,
                List.of(new TextractAnalysisSnapshot.ExpenseDocumentSnapshot(
                        1,
                        List.of(
                                field("VENDOR_NAME", "Acme Ltd", null),
                                field("INVOICE_RECEIPT_DATE", date, null),
                                field("INVOICE_RECEIPT_ID", invoiceNumber, null),
                                field("CURRENCY", currency, null),
                                field("SUBTOTAL", "90.00", currency),
                                field("TAX", "10.00", currency),
                                field("TOTAL", "100.00", currency)),
                        List.of(),
                        List.of())));
    }

    private TextractAnalysisSnapshot.ExpenseFieldSnapshot field(
            String type,
            String value,
            String currencyCode
    ) {
        return new TextractAnalysisSnapshot.ExpenseFieldSnapshot(
                type,
                type,
                98.0,
                value,
                98.0,
                currencyCode,
                currencyCode == null ? null : 98.0,
                1,
                false);
    }

    private String resultPath(UUID companyId, UUID documentId) {
        return "/api/v1/companies/" + companyId + "/documents/" + documentId + "/processing-result";
    }

    private String statusPath(UUID companyId, UUID documentId) {
        return "/api/v1/companies/" + companyId + "/documents/" + documentId + "/processing-status";
    }

    private String analyticsPath(UUID companyId) {
        return "/api/v1/companies/" + companyId + "/analytics";
    }

    private RequestPostProcessor companyToken(UUID companyId, String role) {
        return jwt().jwt(token -> token
                .subject("test-" + role)
                .claim("memberships", List.of(Map.of(
                        "companyId", companyId.toString(),
                        "role", role))));
    }

    @Test
    void serializedDuplicateEventsCreateOnlyOneQueuedJobForTheDocument() throws Exception {
        UUID documentId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        DocumentUploadedEvent firstDelivery = event(documentId, companyId, UUID.randomUUID());
        DocumentUploadedEvent redelivery = event(documentId, companyId, firstDelivery.eventId());

        eventHandler.handle(objectMapper.readValue(
                objectMapper.writeValueAsString(firstDelivery),
                DocumentUploadedEvent.class));
        eventHandler.handle(objectMapper.readValue(
                objectMapper.writeValueAsString(redelivery),
                DocumentUploadedEvent.class));
        eventHandler.handle(event(documentId, companyId, UUID.randomUUID()));

        assertEquals(1, processingJobRepository.count());
        ProcessingJob job = processingJobRepository.findAll().get(0);
        assertEquals(documentId, job.getDocumentId());
        assertEquals(companyId, job.getCompanyId());
        assertEquals(ProcessingJobStatus.QUEUED, job.getStatus());
        assertEquals(1, statusOutboxEventRepository.countByProcessingJobId(job.getId()));
        assertEquals(ProcessingJobStatus.QUEUED.name(), statusEvent(job.getId()).status());
    }

    @Test
    void unsupportedEventTypeIsRejected() {
        DocumentUploadedEvent event = new DocumentUploadedEvent(
                "UNSUPPORTED",
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                "companies/example/original",
                "application/pdf",
                200,
                "INVOICE",
                Instant.now());

        assertThrows(IllegalArgumentException.class, () -> eventHandler.handle(event));
        assertEquals(0, processingJobRepository.count());
    }

    @Test
    void textractPersistenceWritesASeparateEnrichmentRequestOutboxEvent() throws Exception {
        UUID companyId = UUID.randomUUID();
        TextractAnalysisSnapshot snapshot = new TextractAnalysisSnapshot(
                "1.0",
                1,
                List.of(new TextractAnalysisSnapshot.ExpenseDocumentSnapshot(
                        1,
                        List.of(
                                field("VENDOR_NAME", "Acme Ltd", null),
                                field("INVOICE_RECEIPT_DATE", "2024-01-02", null),
                                field("TOTAL", "100.00", "USD")),
                        List.of(new TextractAnalysisSnapshot.LineItemGroupSnapshot(
                                1,
                                List.of(List.of(field("ITEM", "Cloud backup subscription", null))))),
                        List.of())));

        ProcessingJob job = createCompletedResult(companyId, snapshot);

        assertEquals(1, enrichmentOutboxEventRepository.count());
        ExpenseEnrichmentOutboxEvent outboxEvent = enrichmentOutboxEventRepository.findAll().get(0);
        ExpenseEnrichmentRequestedEvent event = objectMapper.readValue(
                outboxEvent.getPayload(),
                ExpenseEnrichmentRequestedEvent.class);
        assertEquals(ExpenseEnrichmentRequestedEvent.EXPENSE_ENRICHMENT_REQUESTED, event.eventType());
        assertEquals(job.getDocumentId(), event.documentId());
        assertEquals(companyId, event.companyId());
        assertEquals("Acme Ltd", event.sourceData().vendor());
        assertEquals(List.of("Cloud backup subscription"), event.sourceData().lineItemDescriptions());

        assertTrue(enrichmentOutboxPublisher.publishNext());
        assertEquals(1, fakeExpenseEnrichmentMessageSender.messages().size());
        assertEquals(outboxEvent.getPayload(), fakeExpenseEnrichmentMessageSender.messages().get(0));
        assertEquals(snapshot, objectMapper.readValue(
                extractionResultRepository.findByProcessingJobId(job.getId()).orElseThrow().getRawResultJson(),
                TextractAnalysisSnapshot.class));
    }

    @Test
    void queuedJobStartsTextractAndPersistsSubmissionDetails() {
        UUID documentId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        eventHandler.handle(event(documentId, companyId, UUID.randomUUID()));
        ProcessingJob queuedJob = processingJobRepository.findAll().get(0);

        assertTrue(textractJobDispatcher.startNextQueuedJob());

        ProcessingJob submittedJob = processingJobRepository.findById(queuedJob.getId()).orElseThrow();
        assertEquals(ProcessingJobStatus.PROCESSING, submittedJob.getStatus());
        assertEquals(TextractSubmissionStatus.SUBMITTED, submittedJob.getTextractStatus());
        assertEquals("textract-job-" + queuedJob.getId(), submittedJob.getTextractJobId());
        assertNotNull(submittedJob.getTextractSubmittedAt());
        assertEquals(1, fakeTextractExpenseAnalysisClient.requests().size());
        FakeTextractExpenseAnalysisClient.StartRequest request =
                fakeTextractExpenseAnalysisClient.requests().get(0);
        assertEquals("clouddoc-test", request.bucket());
        assertEquals(queuedJob.getS3Key(), request.objectKey());
        assertEquals(queuedJob.getId().toString(), request.clientRequestToken());
        assertEquals(queuedJob.getId().toString(), request.jobTag());
        assertEquals(
                "arn:aws:sns:us-east-1:123456789012:textract-completions",
                request.completionTopicArn());
        assertEquals(
                "arn:aws:iam::123456789012:role/textract-notifications",
                request.notificationRoleArn());
        assertEquals(2, statusOutboxEventRepository.countByProcessingJobId(queuedJob.getId()));
        assertFalse(textractJobDispatcher.startNextQueuedJob());
    }

    @Test
    void failedTextractSubmissionRemainsQueuedForRetry() {
        UUID documentId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        eventHandler.handle(event(documentId, companyId, UUID.randomUUID()));
        fakeTextractExpenseAnalysisClient.failNext();

        assertTrue(textractJobDispatcher.startNextQueuedJob());

        ProcessingJob job = processingJobRepository.findAll().get(0);
        assertEquals(ProcessingJobStatus.QUEUED, job.getStatus());
        assertEquals(TextractSubmissionStatus.NOT_STARTED, job.getTextractStatus());
        assertEquals(1, job.getStartAttemptCount());
        assertEquals("Simulated Textract start failure", job.getLastError());
        assertTrue(job.getNextAttemptAt().isAfter(Instant.now()));
        assertFalse(textractJobDispatcher.startNextQueuedJob());
    }

    @Test
    void successfulTextractCompletionPersistsTraceableSnapshotAndIgnoresDuplicateNotifications() {
        ProcessingJob job = submittedJob();
        TextractAnalysisSnapshot snapshot = new TextractAnalysisSnapshot(
                "1.0",
                2,
                List.of(new TextractAnalysisSnapshot.ExpenseDocumentSnapshot(
                        1,
                        List.of(new TextractAnalysisSnapshot.ExpenseFieldSnapshot(
                                "TOTAL",
                                "Total",
                                99.0,
                                "125.00",
                                98.5,
                                "USD",
                                97.0,
                                2,
                                false)),
                        List.of(),
                        List.of())));
        fakeTextractExpenseAnalysisClient.setSnapshot(snapshot);
        TextractCompletionNotification notification = notification(job, "SUCCEEDED", null);

        textractCompletionHandler.handle(notification);
        textractCompletionHandler.handle(notification);

        ProcessingJob completedJob = processingJobRepository.findById(job.getId()).orElseThrow();
        ExpenseExtractionResult result = extractionResultRepository.findByDocumentIdAndCompanyId(
                job.getDocumentId(),
                job.getCompanyId()).orElseThrow();
        assertEquals(TextractResultStatus.SUCCEEDED, completedJob.getTextractResultStatus());
        assertEquals(job.getId(), result.getProcessingJobId());
        assertEquals(job.getDocumentId(), result.getDocumentId());
        assertEquals(job.getCompanyId(), result.getCompanyId());
        assertEquals("textract-job-" + job.getId(), result.getTextractJobId());
        assertEquals(2, result.getPageCount());
        assertTrue(result.getRawResultJson().contains("\"value\":\"125.00\""));
        assertEquals(1, fakeTextractExpenseAnalysisClient.resultRequests());
        assertEquals(ValidationStatus.REVIEW_REQUIRED, extractionResultRepository
                .findByDocumentIdAndCompanyId(job.getDocumentId(), job.getCompanyId())
                .orElseThrow()
                .getValidationStatus());
    }

    @Test
    void failedTextractCompletionUpdatesStatusWithoutCreatingAnExtractionResult() {
        ProcessingJob job = submittedJob();

        textractCompletionHandler.handle(notification(job, "FAILED", "Unsupported document"));

        ProcessingJob failedJob = processingJobRepository.findById(job.getId()).orElseThrow();
        assertEquals(TextractResultStatus.FAILED, failedJob.getTextractResultStatus());
        assertEquals(ProcessingJobStatus.FAILED, failedJob.getStatus());
        assertEquals("Unsupported document", failedJob.getLastError());
        assertEquals(0, extractionResultRepository.count());
    }

    @Test
    void partialTextractCompletionIsPersistedAsPartialSuccess() {
        ProcessingJob job = submittedJob();
        fakeTextractExpenseAnalysisClient.setSnapshot(new TextractAnalysisSnapshot("1.0", 1, List.of()));

        textractCompletionHandler.handle(notification(job, "PARTIAL_SUCCESS", "Some pages were skipped"));

        ProcessingJob completedJob = processingJobRepository.findById(job.getId()).orElseThrow();
        assertEquals(TextractResultStatus.PARTIAL_SUCCESS, completedJob.getTextractResultStatus());
        assertEquals(ProcessingJobStatus.ENRICHING, completedJob.getStatus());
        assertEquals(EnrichmentStatus.PENDING, completedJob.getEnrichmentStatus());
        assertEquals(1, extractionResultRepository.count());
    }

    @Test
    void processingResultReadsAreAuthenticatedAndCompanyScoped() throws Exception {
        UUID companyId = UUID.randomUUID();
        UUID otherCompanyId = UUID.randomUUID();
        ProcessingJob job = createCompletedResult(companyId, validInvoiceSnapshot());

        mockMvc.perform(get(resultPath(companyId, job.getDocumentId()))
                        .with(companyToken(companyId, "EMPLOYEE")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.textractResultStatus").value("SUCCEEDED"))
                .andExpect(jsonPath("$.validationStatus").value("VALID"))
                .andExpect(jsonPath("$.reviewDecision").value("PENDING"))
                .andExpect(jsonPath("$.currentResult.expenseDocuments[0].summaryFields[0].value")
                        .value("Acme Ltd"));

        mockMvc.perform(get(statusPath(companyId, job.getDocumentId()))
                        .with(companyToken(companyId, "EMPLOYEE")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.enrichmentStatus").value("COMPLETED"))
                .andExpect(jsonPath("$.validationStatus").value("VALID"));

        mockMvc.perform(get(resultPath(companyId, job.getDocumentId())))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get(resultPath(otherCompanyId, job.getDocumentId()))
                        .with(companyToken(otherCompanyId, "COMPANY_ADMIN")))
                .andExpect(status().isNotFound());
    }

    @Test
    void processingStatusTracksEnrichmentAndNonBlockingFailure() throws Exception {
        UUID companyId = UUID.randomUUID();
        ProcessingJob job = createEnrichmentPendingJob(companyId, validInvoiceSnapshot());

        assertEquals(ProcessingJobStatus.ENRICHING, job.getStatus());
        assertEquals(EnrichmentStatus.PENDING, job.getEnrichmentStatus());
        mockMvc.perform(post(resultPath(companyId, job.getDocumentId()) + "/review")
                        .with(companyToken(companyId, "REVIEWER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"action": "APPROVE", "reason": "Wait for AI"}
                                """))
                .andExpect(status().isConflict());

        completeEnrichment(job, ExpenseEnrichmentStatusChangedEvent.FAILED, null);

        ProcessingJob updated = processingJobRepository.findById(job.getId()).orElseThrow();
        assertEquals(ProcessingJobStatus.COMPLETED, updated.getStatus());
        assertEquals(EnrichmentStatus.FAILED, updated.getEnrichmentStatus());
        assertNotNull(updated.getCompletedAt());
        try {
            assertFalse(enrichmentOutcomeService.handle(
                    statusEventFor(job, ExpenseEnrichmentStatusChangedEvent.FAILED, null)));
        } catch (Exception exception) {
            throw new IllegalStateException("Could not create duplicate enrichment outcome", exception);
        }
    }

    @Test
    void employeesCannotCorrectButReviewersCanCorrectAndAuditTheChange() throws Exception {
        UUID companyId = UUID.randomUUID();
        ProcessingJob job = createCompletedResult(companyId, validInvoiceSnapshot());
        String correction = """
                {
                  "corrections": [
                    {"expenseIndex": 1, "fieldType": "TOTAL", "value": "101.00"}
                  ],
                  "reason": "Corrected against the source invoice"
                }
                """;

        mockMvc.perform(patch(resultPath(companyId, job.getDocumentId()) + "/corrections")
                        .with(companyToken(companyId, "EMPLOYEE"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(correction))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch(resultPath(companyId, job.getDocumentId()) + "/corrections")
                        .with(companyToken(companyId, "REVIEWER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(correction))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.validationStatus").value("REVIEW_REQUIRED"))
                .andExpect(jsonPath("$.currentResult.expenseDocuments[0].summaryFields[6].value").value("101.00"))
                .andExpect(jsonPath("$.originalTextractResult.expenseDocuments[0].summaryFields[6].value")
                        .value("100.00"));

        mockMvc.perform(get(resultPath(companyId, job.getDocumentId()) + "/review-history")
                        .with(companyToken(companyId, "EMPLOYEE")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].action").value("CORRECTION"))
                .andExpect(jsonPath("$[0].reason").value("Corrected against the source invoice"))
                .andExpect(jsonPath("$[0].actorSubject").value("test-REVIEWER"));
    }

    @Test
    void reviewersCanApproveReviewRequiredResultsAndDecisionsAreAuditedAndFinal() throws Exception {
        UUID companyId = UUID.randomUUID();
        ProcessingJob job = createCompletedResult(companyId, validInvoiceSnapshot());
        String decision = """
                {"action": "APPROVE", "reason": "Reviewed against the original document"}
                """;

        mockMvc.perform(post(resultPath(companyId, job.getDocumentId()) + "/review")
                        .with(companyToken(companyId, "REVIEWER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(decision))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewDecision").value("APPROVED"))
                .andExpect(jsonPath("$.reviewedBy").value("test-REVIEWER"));
        assertEquals(ProcessingJobStatus.COMPLETED,
                processingJobRepository.findById(job.getId()).orElseThrow().getStatus());

        mockMvc.perform(post(resultPath(companyId, job.getDocumentId()) + "/review")
                        .with(companyToken(companyId, "COMPANY_ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(decision))
                .andExpect(status().isConflict());
    }

    @Test
    void invalidDatesCannotBeApprovedUntilCorrected() throws Exception {
        UUID companyId = UUID.randomUUID();
        ProcessingJob job = createCompletedResult(companyId, validInvoiceSnapshot("not-a-date"));
        String decision = """
                {"action": "APPROVE", "reason": "Reviewed"}
                """;

        mockMvc.perform(post(resultPath(companyId, job.getDocumentId()) + "/review")
                        .with(companyToken(companyId, "COMPANY_ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(decision))
                .andExpect(status().isUnprocessableEntity());

        String correction = """
                {
                  "corrections": [
                    {"expenseIndex": 1, "fieldType": "INVOICE_RECEIPT_DATE", "value": "2024-01-02"}
                  ],
                  "reason": "Corrected the date from the invoice"
                }
                """;
        mockMvc.perform(patch(resultPath(companyId, job.getDocumentId()) + "/corrections")
                        .with(companyToken(companyId, "COMPANY_ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(correction))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.validationStatus").value("VALID"));
    }

    @Test
    void statusEventOutboxRetriesAndPublishesTheStatusContract() throws Exception {
        UUID documentId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        eventHandler.handle(event(documentId, companyId, UUID.randomUUID()));
        ProcessingJob job = processingJobRepository.findByDocumentIdAndCompanyId(documentId, companyId)
                .orElseThrow();

        fakeProcessingStatusMessageSender.failNext();
        assertTrue(statusOutboxPublisher.publishNext());
        ProcessingStatusOutboxEvent failedEvent = statusOutboxEventRepository.findAll().get(0);
        assertEquals(1, failedEvent.getAttemptCount());
        assertEquals("Simulated status send failure", failedEvent.getLastError());
        assertFalse(statusOutboxPublisher.publishNext());

        processingStatusService.transition(job, ProcessingJobStatus.PROCESSING, null, null);
        assertTrue(statusOutboxPublisher.publishNext());
        ProcessingStatusChangedEvent published = objectMapper.readValue(
                fakeProcessingStatusMessageSender.messages().get(0),
                ProcessingStatusChangedEvent.class);
        assertEquals(ProcessingStatusChangedEvent.PROCESSING_STATUS_CHANGED, published.eventType());
        assertEquals(job.getId(), published.processingJobId());
        assertEquals(ProcessingJobStatus.QUEUED.name(), published.previousStatus());
        assertEquals(ProcessingJobStatus.PROCESSING.name(), published.status());
        assertNotNull(published.changedAt());
    }

    @Test
    void processingStatusEndpointRequiresAuthenticationAndCompanyMembership() throws Exception {
        UUID companyId = UUID.randomUUID();
        ProcessingJob job = submittedJob(companyId);

        mockMvc.perform(get(statusPath(companyId, job.getDocumentId())))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get(statusPath(companyId, job.getDocumentId()))
                        .with(companyToken(UUID.randomUUID(), "COMPANY_ADMIN")))
                .andExpect(status().isForbidden());
    }

    private ProcessingStatusChangedEvent statusEvent(UUID processingJobId) throws Exception {
        ProcessingStatusOutboxEvent event = statusOutboxEventRepository.findAll().stream()
                .filter(outboxEvent -> outboxEvent.getProcessingJobId().equals(processingJobId))
                .findFirst()
                .orElseThrow();
        return objectMapper.readValue(event.getPayload(), ProcessingStatusChangedEvent.class);
    }

    private ProcessingJob submittedJob() {
        return submittedJob(UUID.randomUUID());
    }

    private ProcessingJob submittedJob(UUID companyId) {
        UUID jobId = UUID.randomUUID();
        ProcessingJob job = new ProcessingJob(
                jobId,
                UUID.randomUUID(),
                UUID.randomUUID(),
                companyId,
                "companies/example/original",
                ProcessingJobStatus.QUEUED,
                Instant.now());
        job.markTextractSubmitted("textract-job-" + jobId, Instant.now());
        ProcessingJob savedJob = processingJobRepository.save(job);
        processingStatusService.transition(savedJob, ProcessingJobStatus.PROCESSING, null, null);
        return savedJob;
    }

    private TextractCompletionNotification notification(ProcessingJob job, String status, String message) {
        return new TextractCompletionNotification(
                job.getTextractJobId(),
                status,
                "StartExpenseAnalysis",
                message);
    }

    private DocumentUploadedEvent event(UUID documentId, UUID companyId, UUID eventId) {
        return DocumentUploadedEvent.documentUploaded(
                eventId,
                documentId,
                companyId,
                "companies/" + companyId + "/documents/" + documentId + "/original",
                "application/pdf",
                2048,
                "INVOICE",
                Instant.now());
    }

    @TestConfiguration
    static class TestTextractConfiguration {

        @Bean
        FakeTextractExpenseAnalysisClient fakeTextractExpenseAnalysisClient() {
            return new FakeTextractExpenseAnalysisClient();
        }

        @Bean
        FakeProcessingStatusMessageSender fakeProcessingStatusMessageSender() {
            return new FakeProcessingStatusMessageSender();
        }

        @Bean
        FakeExpenseEnrichmentMessageSender fakeExpenseEnrichmentMessageSender() {
            return new FakeExpenseEnrichmentMessageSender();
        }
    }

    static class FakeExpenseEnrichmentMessageSender implements ExpenseEnrichmentMessageSender {

        private final List<String> messages = new java.util.concurrent.CopyOnWriteArrayList<>();

        @Override
        public void send(String messageBody) {
            messages.add(messageBody);
        }

        void clear() {
            messages.clear();
        }

        List<String> messages() {
            return List.copyOf(messages);
        }
    }

    static class FakeProcessingStatusMessageSender implements ProcessingStatusMessageSender {

        private final List<String> messages = new java.util.concurrent.CopyOnWriteArrayList<>();
        private volatile boolean failNext;

        @Override
        public void send(String messageBody) {
            if (failNext) {
                failNext = false;
                throw new IllegalStateException("Simulated status send failure");
            }
            messages.add(messageBody);
        }

        void failNext() {
            failNext = true;
        }

        void clear() {
            messages.clear();
            failNext = false;
        }

        List<String> messages() {
            return List.copyOf(messages);
        }
    }

    static class FakeTextractExpenseAnalysisClient implements TextractExpenseAnalysisClient {

        private final List<StartRequest> requests = new java.util.concurrent.CopyOnWriteArrayList<>();
        private volatile boolean failNext;

        @Override
        public String startExpenseAnalysis(
                String bucket,
                String objectKey,
                String clientRequestToken,
                String jobTag,
                String completionTopicArn,
                String notificationRoleArn
        ) {
            if (failNext) {
                failNext = false;
                throw new IllegalStateException("Simulated Textract start failure");
            }
            requests.add(new StartRequest(
                    bucket,
                    objectKey,
                    clientRequestToken,
                    jobTag,
                    completionTopicArn,
                    notificationRoleArn));
            return "textract-job-" + clientRequestToken;
        }

        private TextractAnalysisSnapshot snapshot =
                new TextractAnalysisSnapshot("1.0", 0, List.of());
        private int resultRequests;

        @Override
        public TextractAnalysisSnapshot getExpenseAnalysis(String textractJobId) {
            resultRequests++;
            return snapshot;
        }

        void setSnapshot(TextractAnalysisSnapshot snapshot) {
            this.snapshot = snapshot;
        }

        int resultRequests() {
            return resultRequests;
        }

        void failNext() {
            failNext = true;
        }

        void clear() {
            requests.clear();
            failNext = false;
            snapshot = new TextractAnalysisSnapshot("1.0", 0, List.of());
            resultRequests = 0;
        }

        List<StartRequest> requests() {
            return List.copyOf(requests);
        }

        record StartRequest(
                String bucket,
                String objectKey,
                String clientRequestToken,
                String jobTag,
                String completionTopicArn,
                String notificationRoleArn
        ) {
        }
    }
}
