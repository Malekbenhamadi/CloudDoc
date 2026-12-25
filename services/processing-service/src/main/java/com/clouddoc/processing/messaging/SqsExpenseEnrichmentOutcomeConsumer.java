package com.clouddoc.processing.messaging;

import com.clouddoc.contracts.events.ExpenseEnrichmentStatusChangedEvent;
import com.clouddoc.processing.services.ExpenseEnrichmentOutcomeService;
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
public class SqsExpenseEnrichmentOutcomeConsumer {

    private static final Logger LOGGER = LoggerFactory.getLogger(SqsExpenseEnrichmentOutcomeConsumer.class);

    private final SqsClient sqsClient;
    private final ObjectMapper objectMapper;
    private final ExpenseEnrichmentOutcomeService outcomeService;
    private final String queueUrl;

    public SqsExpenseEnrichmentOutcomeConsumer(
            SqsClient sqsClient,
            ObjectMapper objectMapper,
            ExpenseEnrichmentOutcomeService outcomeService,
            @Value("${aws.sqs.expense-enrichment-status-queue-url}") String queueUrl
    ) {
        this.sqsClient = sqsClient;
        this.objectMapper = objectMapper;
        this.outcomeService = outcomeService;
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
            ExpenseEnrichmentStatusChangedEvent event =
                    objectMapper.readValue(message.body(), ExpenseEnrichmentStatusChangedEvent.class);
            outcomeService.handle(event);
            sqsClient.deleteMessage(DeleteMessageRequest.builder()
                    .queueUrl(queueUrl)
                    .receiptHandle(message.receiptHandle())
                    .build());
        } catch (JsonProcessingException exception) {
            LOGGER.error("Received an invalid enrichment status message {}; leaving it for queue redrive",
                    message.messageId(), exception);
        } catch (RuntimeException exception) {
            LOGGER.error("Failed to process enrichment status message {}; leaving it for retry",
                    message.messageId(), exception);
        }
    }
}
