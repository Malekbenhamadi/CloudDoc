package com.clouddoc.document.messaging;

public interface OutboxMessageSender {

    void send(String messageBody);
}
