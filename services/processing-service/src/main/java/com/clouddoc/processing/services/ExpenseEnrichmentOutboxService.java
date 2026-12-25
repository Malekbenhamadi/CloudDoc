package com.clouddoc.processing.services;

import com.clouddoc.contracts.events.ExpenseEnrichmentRequestedEvent;
import com.clouddoc.contracts.events.ExpenseEnrichmentRequestedEvent.ExpenseSourceData;
import com.clouddoc.processing.dto.TextractAnalysisSnapshot;
import com.clouddoc.processing.dto.TextractAnalysisSnapshot.ExpenseDocumentSnapshot;
import com.clouddoc.processing.dto.TextractAnalysisSnapshot.ExpenseFieldSnapshot;
import com.clouddoc.processing.dto.TextractAnalysisSnapshot.LineItemGroupSnapshot;
import com.clouddoc.processing.entities.ExpenseEnrichmentOutboxEvent;
import com.clouddoc.processing.entities.ProcessingJob;
import com.clouddoc.processing.repositories.ExpenseEnrichmentOutboxEventRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class ExpenseEnrichmentOutboxService {

    private static final int MAX_LINE_ITEMS = 40;
    private static final int MAX_FIELD_LENGTH = 300;

    private final ExpenseEnrichmentOutboxEventRepository outboxRepository;
    private final ObjectMapper objectMapper;

    public ExpenseEnrichmentOutboxService(
            ExpenseEnrichmentOutboxEventRepository outboxRepository,
            ObjectMapper objectMapper
    ) {
        this.outboxRepository = outboxRepository;
        this.objectMapper = objectMapper;
    }

    public void requestEnrichment(ProcessingJob job, UUID resultId, TextractAnalysisSnapshot snapshot) {
        ExpenseEnrichmentRequestedEvent event = new ExpenseEnrichmentRequestedEvent(
                ExpenseEnrichmentRequestedEvent.EXPENSE_ENRICHMENT_REQUESTED,
                UUID.randomUUID(),
                resultId,
                job.getId(),
                job.getDocumentId(),
                job.getCompanyId(),
                sourceData(snapshot),
                Instant.now());
        try {
            outboxRepository.save(new ExpenseEnrichmentOutboxEvent(
                    event.eventId(),
                    job.getId(),
                    objectMapper.writeValueAsString(event),
                    event.requestedAt()));
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Could not serialize expense enrichment request", exception);
        }
    }

    private ExpenseSourceData sourceData(TextractAnalysisSnapshot snapshot) {
        if (snapshot.expenseDocuments() == null || snapshot.expenseDocuments().isEmpty()) {
            return new ExpenseSourceData(null, List.of());
        }
        ExpenseDocumentSnapshot document = snapshot.expenseDocuments().get(0);
        List<ExpenseFieldSnapshot> fields = document.summaryFields() == null
                ? List.of()
                : document.summaryFields();
        String vendor = value(fields, "VENDOR_NAME", "VENDOR");
        return new ExpenseSourceData(vendor, descriptions(document.lineItemGroups()));
    }

    private List<String> descriptions(List<LineItemGroupSnapshot> groups) {
        List<String> descriptions = new ArrayList<>();
        if (groups == null) {
            return descriptions;
        }
        for (LineItemGroupSnapshot group : groups) {
            if (group.lineItems() == null) {
                continue;
            }
            for (List<ExpenseFieldSnapshot> item : group.lineItems()) {
                if (descriptions.size() == MAX_LINE_ITEMS) {
                    return List.copyOf(descriptions);
                }
                String description = value(item, "ITEM", "DESCRIPTION");
                if (description != null) {
                    descriptions.add(description);
                }
            }
        }
        return List.copyOf(descriptions);
    }

    private String value(List<ExpenseFieldSnapshot> fields, String... fieldTypes) {
        ExpenseFieldSnapshot field = findField(fields, fieldTypes);
        return field == null ? null : bounded(field.value());
    }

    private ExpenseFieldSnapshot findField(List<ExpenseFieldSnapshot> fields, String... fieldTypes) {
        for (String fieldType : fieldTypes) {
            for (ExpenseFieldSnapshot field : fields) {
                if (fieldType.equals(field.fieldType())) {
                    return field;
                }
            }
        }
        return null;
    }

    private String bounded(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String normalized = value.trim().replaceAll("\\s+", " ");
        return normalized.length() > MAX_FIELD_LENGTH
                ? normalized.substring(0, MAX_FIELD_LENGTH)
                : normalized;
    }
}
