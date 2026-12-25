package com.clouddoc.processing.messaging;

import com.clouddoc.processing.services.ProcessingStatusOutboxPublisher;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@Profile("!test")
public class ProcessingStatusOutboxScheduler {

    private final ProcessingStatusOutboxPublisher outboxPublisher;

    public ProcessingStatusOutboxScheduler(ProcessingStatusOutboxPublisher outboxPublisher) {
        this.outboxPublisher = outboxPublisher;
    }

    @Scheduled(fixedDelayString = "${messaging.status-outbox.dispatch-delay-ms:1000}")
    public void publishNext() {
        outboxPublisher.publishNext();
    }
}
