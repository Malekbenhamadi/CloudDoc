package com.clouddoc.enrichment.services;

import com.clouddoc.contracts.events.ExpenseEnrichmentRequestedEvent;
import com.clouddoc.contracts.events.ExpenseEnrichmentStatusChangedEvent;
import com.clouddoc.enrichment.entities.ExpenseEnrichment;
import com.clouddoc.enrichment.entities.ExpenseEnrichmentStatusOutboxEvent;
import com.clouddoc.enrichment.repositories.ExpenseEnrichmentStatusOutboxEventRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.UUID;

@Service
public class ExpenseEnrichmentStatusOutboxService {

    private final ExpenseEnrichmentStatusOutboxEventRepository outboxRepository;
    private final ObjectMapper objectMapper;

    public ExpenseEnrichmentStatusOutboxService(
            ExpenseEnrichmentStatusOutboxEventRepository outboxRepository,
            ObjectMapper objectMapper
    ) {
        this.outboxRepository = outboxRepository;
        this.objectMapper = objectMapper;
    }

    public void recordOutcome(
            ExpenseEnrichmentRequestedEvent request,
            ExpenseEnrichment enrichment
    ) {
        Instant changedAt = enrichment.getCreatedAt();
        ExpenseEnrichmentStatusChangedEvent event = new ExpenseEnrichmentStatusChangedEvent(
                ExpenseEnrichmentStatusChangedEvent.EXPENSE_ENRICHMENT_STATUS_CHANGED,
                UUID.randomUUID(),
                request.eventId(),
                request.resultId(),
                request.processingJobId(),
                request.documentId(),
                request.companyId(),
                enrichment.getStatus().name(),
                enrichment.getCategory() == null ? null : enrichment.getCategory().name(),
                changedAt);
        try {
            outboxRepository.save(new ExpenseEnrichmentStatusOutboxEvent(
                    event.eventId(),
                    request.processingJobId(),
                    objectMapper.writeValueAsString(event),
                    changedAt));
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Could not serialize expense enrichment outcome", exception);
        }
    }
}
