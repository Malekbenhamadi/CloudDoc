package com.clouddoc.enrichment.messaging;

public interface ExpenseEnrichmentStatusMessageSender {

    void send(String messageBody);
}
