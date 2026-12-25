package com.clouddoc.document.config;

import com.clouddoc.document.messaging.OutboxMessageSender;
import com.clouddoc.document.services.DocumentOutboxPublisher;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.SendMessageRequest;

@Configuration
@EnableScheduling
@Profile("!test")
public class OutboxSqsConfiguration {

    @Bean(destroyMethod = "close")
    SqsClient sqsClient(software.amazon.awssdk.regions.Region awsRegion) {
        return SqsClient.builder()
                .region(awsRegion)
                .build();
    }

    @Bean
    OutboxMessageSender outboxMessageSender(
            SqsClient sqsClient,
            @Value("${aws.sqs.document-uploaded-queue-url}") String queueUrl
    ) {
        return messageBody -> sqsClient.sendMessage(SendMessageRequest.builder()
                .queueUrl(queueUrl)
                .messageBody(messageBody)
                .build());
    }

    @Bean
    OutboxScheduler outboxScheduler(DocumentOutboxPublisher publisher) {
        return new OutboxScheduler(publisher);
    }

    static class OutboxScheduler {

        private final DocumentOutboxPublisher publisher;

        OutboxScheduler(DocumentOutboxPublisher publisher) {
            this.publisher = publisher;
        }

        @Scheduled(fixedDelayString = "${messaging.outbox.poll-delay-ms:1000}")
        public void publishNext() {
            publisher.publishNext();
        }
    }
}
