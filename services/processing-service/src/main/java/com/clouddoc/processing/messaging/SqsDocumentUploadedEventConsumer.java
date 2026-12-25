package com.clouddoc.processing.messaging;

import com.clouddoc.contracts.events.DocumentUploadedEvent;
import com.clouddoc.processing.handlers.DocumentUploadedEventHandler;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.DeleteMessageRequest;
import software.amazon.awssdk.services.sqs.model.Message;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageRequest;

@Component
@Profile("!test")
public class SqsDocumentUploadedEventConsumer {

    private static final Logger LOGGER = LoggerFactory.getLogger(SqsDocumentUploadedEventConsumer.class);

    private final SqsClient sqsClient;
    private final ObjectMapper objectMapper;
    private final DocumentUploadedEventHandler eventHandler;
    private final String queueUrl;

    public SqsDocumentUploadedEventConsumer(
            SqsClient sqsClient,
            ObjectMapper objectMapper,
            DocumentUploadedEventHandler eventHandler,
            @Value("${aws.sqs.document-uploaded-queue-url}") String queueUrl
    ) {
        this.sqsClient = sqsClient;
        this.objectMapper = objectMapper;
        this.eventHandler = eventHandler;
        this.queueUrl = queueUrl;
    }

    @Scheduled(fixedDelayString = "${messaging.sqs.poll-delay-ms:1000}")
    public void pollQueue() {
        var response = sqsClient.receiveMessage(ReceiveMessageRequest.builder()
                .queueUrl(queueUrl)
                .maxNumberOfMessages(10)
                .waitTimeSeconds(10)
                .visibilityTimeout(60)
                .build());

        for (Message message : response.messages()) {
            handleMessage(message);
        }
    }

    private void handleMessage(Message message) {
        try {
            DocumentUploadedEvent event = objectMapper.readValue(message.body(), DocumentUploadedEvent.class);
            eventHandler.handle(event);
            sqsClient.deleteMessage(DeleteMessageRequest.builder()
                    .queueUrl(queueUrl)
                    .receiptHandle(message.receiptHandle())
                    .build());
        } catch (JsonProcessingException exception) {
            LOGGER.error("Received an invalid document-uploaded message; leaving it for queue redrive", exception);
        } catch (RuntimeException exception) {
            LOGGER.error("Failed to process SQS message {}; leaving it for retry", message.messageId(), exception);
        }
    }
}
