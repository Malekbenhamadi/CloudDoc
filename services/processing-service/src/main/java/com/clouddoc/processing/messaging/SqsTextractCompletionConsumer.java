package com.clouddoc.processing.messaging;

import com.clouddoc.processing.handlers.TextractCompletionHandler;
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
public class SqsTextractCompletionConsumer {

    private static final Logger LOGGER = LoggerFactory.getLogger(SqsTextractCompletionConsumer.class);

    private final SqsClient sqsClient;
    private final TextractCompletionNotificationParser notificationParser;
    private final TextractCompletionHandler completionHandler;
    private final String queueUrl;

    public SqsTextractCompletionConsumer(
            SqsClient sqsClient,
            TextractCompletionNotificationParser notificationParser,
            TextractCompletionHandler completionHandler,
            @Value("${aws.sqs.textract-completion-queue-url}") String queueUrl
    ) {
        this.sqsClient = sqsClient;
        this.notificationParser = notificationParser;
        this.completionHandler = completionHandler;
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
            completionHandler.handle(notificationParser.parse(message.body()));
            sqsClient.deleteMessage(DeleteMessageRequest.builder()
                    .queueUrl(queueUrl)
                    .receiptHandle(message.receiptHandle())
                    .build());
        } catch (RuntimeException exception) {
            LOGGER.error("Failed to process Textract message {}; leaving it for retry", message.messageId(), exception);
        }
    }
}
