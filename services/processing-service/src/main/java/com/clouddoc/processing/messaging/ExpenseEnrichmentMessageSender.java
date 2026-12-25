package com.clouddoc.processing.messaging;

public interface ExpenseEnrichmentMessageSender {

    void send(String messageBody);
}
