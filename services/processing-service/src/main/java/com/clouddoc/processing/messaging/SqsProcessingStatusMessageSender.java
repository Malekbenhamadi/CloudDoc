package com.clouddoc.processing.messaging;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.SendMessageRequest;

@Component
@Profile("!test")
public class SqsProcessingStatusMessageSender implements ProcessingStatusMessageSender {

    private final SqsClient sqsClient;
    private final String queueUrl;

    public SqsProcessingStatusMessageSender(
            SqsClient sqsClient,
            @Value("${aws.sqs.processing-status-events-queue-url}") String queueUrl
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
