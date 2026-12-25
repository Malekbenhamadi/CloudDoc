package com.clouddoc.processing.messaging;

import com.clouddoc.processing.services.ExpenseEnrichmentOutboxPublisher;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@Profile("!test")
public class ExpenseEnrichmentOutboxScheduler {

    private final ExpenseEnrichmentOutboxPublisher outboxPublisher;

    public ExpenseEnrichmentOutboxScheduler(ExpenseEnrichmentOutboxPublisher outboxPublisher) {
        this.outboxPublisher = outboxPublisher;
    }

    @Scheduled(fixedDelayString = "${messaging.enrichment-outbox.dispatch-delay-ms:1000}")
    public void publishNext() {
        outboxPublisher.publishNext();
    }
}
