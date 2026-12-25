package com.clouddoc.enrichment.clients;

import com.clouddoc.contracts.events.ExpenseEnrichmentRequestedEvent.ExpenseSourceData;
import com.clouddoc.enrichment.dto.ExpenseEnrichmentSuggestion;

public interface ExpenseEnricher {

    ExpenseEnrichmentSuggestion enrich(ExpenseSourceData sourceData);
}
