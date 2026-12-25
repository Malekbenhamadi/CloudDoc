package com.clouddoc.enrichment.services;

import com.clouddoc.contracts.events.ExpenseEnrichmentRequestedEvent;
import com.clouddoc.enrichment.clients.ExpenseEnricher;
import com.clouddoc.enrichment.dto.ExpenseEnrichmentResponse;
import com.clouddoc.enrichment.dto.ExpenseEnrichmentSuggestion;
import com.clouddoc.enrichment.entities.ExpenseEnrichment;
import com.clouddoc.enrichment.repositories.ExpenseEnrichmentRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.UUID;

@Service
public class ExpenseEnrichmentService {

    private final ExpenseEnrichmentRepository enrichmentRepository;
    private final ExpenseEnricher expenseEnricher;
    private final CompanyAccessService companyAccessService;

    public ExpenseEnrichmentService(
            ExpenseEnrichmentRepository enrichmentRepository,
            ExpenseEnricher expenseEnricher,
            CompanyAccessService companyAccessService
    ) {
        this.enrichmentRepository = enrichmentRepository;
        this.expenseEnricher = expenseEnricher;
        this.companyAccessService = companyAccessService;
    }

    @Transactional
    public void handle(ExpenseEnrichmentRequestedEvent event, String modelId) {
        validateEvent(event);
        if (enrichmentRepository.existsByResultId(event.resultId())) {
            return;
        }
        ExpenseEnrichmentSuggestion suggestion = expenseEnricher.enrich(event.sourceData());
        enrichmentRepository.save(new ExpenseEnrichment(
                UUID.randomUUID(),
                event.eventId(),
                event.resultId(),
                event.documentId(),
                event.companyId(),
                suggestion.category(),
                suggestion.normalizedVendor(),
                suggestion.summary(),
                modelId,
                Instant.now()));
    }

    @Transactional(readOnly = true)
    public ExpenseEnrichmentResponse get(UUID companyId, UUID documentId, Jwt jwt) {
        companyAccessService.requireCompanyMember(jwt, companyId);
        ExpenseEnrichment result = enrichmentRepository.findByDocumentIdAndCompanyId(documentId, companyId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Expense enrichment is not available"));
        return new ExpenseEnrichmentResponse(
                result.getResultId(),
                result.getDocumentId(),
                result.getCategory(),
                result.getNormalizedVendor(),
                result.getSummary(),
                result.getModelId(),
                result.getCreatedAt());
    }

    private void validateEvent(ExpenseEnrichmentRequestedEvent event) {
        if (event == null
                || !ExpenseEnrichmentRequestedEvent.EXPENSE_ENRICHMENT_REQUESTED.equals(event.eventType())
                || event.eventId() == null
                || event.resultId() == null
                || event.documentId() == null
                || event.companyId() == null
                || event.sourceData() == null
                || event.sourceData().lineItemDescriptions() == null
                || event.sourceData().lineItemDescriptions().size() > 40
                || exceedsLength(event.sourceData().vendor(), 300)
                || event.sourceData().lineItemDescriptions().stream()
                        .anyMatch(description -> exceedsLength(description, 300))) {
            throw new IllegalArgumentException("Expense enrichment event is missing required fields");
        }
    }

    private boolean exceedsLength(String value, int maximumLength) {
        return value != null && value.length() > maximumLength;
    }
}
