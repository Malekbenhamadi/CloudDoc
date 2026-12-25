package com.clouddoc.enrichment.messaging;

import com.clouddoc.enrichment.services.ExpenseEnrichmentStatusOutboxPublisher;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@Profile("!test")
public class ExpenseEnrichmentStatusOutboxScheduler {

    private final ExpenseEnrichmentStatusOutboxPublisher outboxPublisher;

    public ExpenseEnrichmentStatusOutboxScheduler(
            ExpenseEnrichmentStatusOutboxPublisher outboxPublisher
    ) {
        this.outboxPublisher = outboxPublisher;
    }

    @Scheduled(fixedDelayString = "${messaging.status-outbox.dispatch-delay-ms:1000}")
    public void publishNext() {
        outboxPublisher.publishNext();
    }
}
