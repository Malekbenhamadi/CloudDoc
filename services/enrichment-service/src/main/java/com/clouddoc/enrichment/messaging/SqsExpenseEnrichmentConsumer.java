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
import software.amazon.awssdk.services.sqs.model.MessageSystemAttributeName;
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
    private final int maxReceiveCount;

    public SqsExpenseEnrichmentConsumer(
            SqsClient sqsClient,
            ObjectMapper objectMapper,
            ExpenseEnrichmentService enrichmentService,
            @Value("${aws.sqs.expense-enrichment-queue-url}") String queueUrl,
            @Value("${aws.bedrock.model-id}") String modelId,
            @Value("${messaging.sqs.max-receive-count:5}") int maxReceiveCount
    ) {
        this.sqsClient = sqsClient;
        this.objectMapper = objectMapper;
        this.enrichmentService = enrichmentService;
        this.queueUrl = queueUrl;
        this.modelId = modelId;
        this.maxReceiveCount = maxReceiveCount;
    }

    @Scheduled(fixedDelayString = "${messaging.sqs.poll-delay-ms:1000}")
    public void pollQueue() {
        var response = sqsClient.receiveMessage(ReceiveMessageRequest.builder()
                .queueUrl(queueUrl)
                .maxNumberOfMessages(5)
                .waitTimeSeconds(10)
                .visibilityTimeout(120)
                .messageSystemAttributeNames(MessageSystemAttributeName.APPROXIMATE_RECEIVE_COUNT)
                .build());
        for (Message message : response.messages()) {
            handleMessage(message);
        }
    }

    private void handleMessage(Message message) {
        ExpenseEnrichmentRequestedEvent event;
        try {
            event = objectMapper.readValue(message.body(), ExpenseEnrichmentRequestedEvent.class);
        } catch (JsonProcessingException exception) {
            LOGGER.error("Received an invalid expense enrichment message {}; leaving it for queue redrive",
                    message.messageId(), exception);
            return;
        }

        try {
            enrichmentService.handle(event, modelId);
            deleteMessage(message);
        } catch (RuntimeException exception) {
            if (receiveCount(message) >= maxReceiveCount) {
                try {
                    enrichmentService.markFailed(event, modelId);
                    deleteMessage(message);
                    LOGGER.error("Expense enrichment failed after {} receives for message {}",
                            maxReceiveCount, message.messageId(), exception);
                } catch (RuntimeException failureException) {
                    LOGGER.error("Could not persist final enrichment failure for message {}; leaving it for retry",
                            message.messageId(), failureException);
                }
            } else {
                LOGGER.error("Failed to process expense enrichment message {}; leaving it for retry",
                        message.messageId(), exception);
            }
        }
    }

    private int receiveCount(Message message) {
        String value = message.attributes().get(MessageSystemAttributeName.APPROXIMATE_RECEIVE_COUNT);
        if (value == null) {
            return 1;
        }
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException exception) {
            throw new IllegalStateException("SQS returned an invalid approximate receive count", exception);
        }
    }

    private void deleteMessage(Message message) {
        sqsClient.deleteMessage(DeleteMessageRequest.builder()
                .queueUrl(queueUrl)
                .receiptHandle(message.receiptHandle())
                .build());
    }
}
