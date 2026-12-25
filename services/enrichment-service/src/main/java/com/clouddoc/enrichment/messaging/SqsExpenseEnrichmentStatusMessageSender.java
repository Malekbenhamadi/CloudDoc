package com.clouddoc.enrichment.messaging;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.SendMessageRequest;

@Component
@Profile("!test")
public class SqsExpenseEnrichmentStatusMessageSender implements ExpenseEnrichmentStatusMessageSender {

    private final SqsClient sqsClient;
    private final String queueUrl;

    public SqsExpenseEnrichmentStatusMessageSender(
            SqsClient sqsClient,
            @Value("${aws.sqs.expense-enrichment-status-queue-url}") String queueUrl
    ) {
        this.sqsClient = sqsClient;
        this.queueUrl = queueUrl;
    }

    @Override
    public void send(String messageBody) {
        sqsClient.sendMessage(SendMessageRequest.builder()
                .queueUrl(queueUrl)
                .messageBody(messageBody)
                .build());
    }
}
