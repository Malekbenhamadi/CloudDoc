package com.clouddoc.enrichment.messaging;

import com.clouddoc.contracts.events.ExpenseEnrichmentRequestedEvent;
import com.clouddoc.enrichment.services.ExpenseEnrichmentService;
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
public class SqsExpenseEnrichmentConsumer {

    private static final Logger LOGGER = LoggerFactory.getLogger(SqsExpenseEnrichmentConsumer.class);

    private final SqsClient sqsClient;
    private final ObjectMapper objectMapper;
    private final ExpenseEnrichmentService enrichmentService;
    private final String queueUrl;
    private final String modelId;

    public SqsExpenseEnrichmentConsumer(
            SqsClient sqsClient,
            ObjectMapper objectMapper,
            ExpenseEnrichmentService enrichmentService,
            @Value("${aws.sqs.expense-enrichment-queue-url}") String queueUrl,
            @Value("${aws.bedrock.model-id}") String modelId
    ) {
        this.sqsClient = sqsClient;
        this.objectMapper = objectMapper;
        this.enrichmentService = enrichmentService;
        this.queueUrl = queueUrl;
        this.modelId = modelId;
    }

    @Scheduled(fixedDelayString = "${messaging.sqs.poll-delay-ms:1000}")
    public void pollQueue() {
        var response = sqsClient.receiveMessage(ReceiveMessageRequest.builder()
                .queueUrl(queueUrl)
                .maxNumberOfMessages(5)
                .waitTimeSeconds(10)
                .visibilityTimeout(120)
                .build());
        for (Message message : response.messages()) {
            handleMessage(message);
        }
    }

    private void handleMessage(Message message) {
        try {
            ExpenseEnrichmentRequestedEvent event =
                    objectMapper.readValue(message.body(), ExpenseEnrichmentRequestedEvent.class);
            enrichmentService.handle(event, modelId);
            sqsClient.deleteMessage(DeleteMessageRequest.builder()
                    .queueUrl(queueUrl)
                    .receiptHandle(message.receiptHandle())
                    .build());
        } catch (JsonProcessingException exception) {
            LOGGER.error("Received an invalid expense enrichment message {}; leaving it for queue redrive",
                    message.messageId(), exception);
        } catch (RuntimeException exception) {
            LOGGER.error("Failed to process expense enrichment message {}; leaving it for retry",
                    message.messageId(), exception);
        }
    }
}
