package com.clouddoc.enrichment.services;

import com.clouddoc.enrichment.entities.ExpenseEnrichmentStatusOutboxEvent;
import com.clouddoc.enrichment.messaging.ExpenseEnrichmentStatusMessageSender;
import com.clouddoc.enrichment.repositories.ExpenseEnrichmentStatusOutboxEventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@Service
public class ExpenseEnrichmentStatusOutboxPublisher {

    private static final Logger LOGGER =
            LoggerFactory.getLogger(ExpenseEnrichmentStatusOutboxPublisher.class);

    private final ExpenseEnrichmentStatusOutboxEventRepository outboxRepository;
    private final ExpenseEnrichmentStatusMessageSender messageSender;

    public ExpenseEnrichmentStatusOutboxPublisher(
            ExpenseEnrichmentStatusOutboxEventRepository outboxRepository,
            ExpenseEnrichmentStatusMessageSender messageSender
    ) {
        this.outboxRepository = outboxRepository;
        this.messageSender = messageSender;
    }

    @Transactional
    public boolean publishNext() {
        List<ExpenseEnrichmentStatusOutboxEvent> events = outboxRepository.findPendingForUpdate(
                Instant.now(),
                PageRequest.of(0, 1));
        if (events.isEmpty()) {
            return false;
        }
        ExpenseEnrichmentStatusOutboxEvent event = events.get(0);
        try {
            messageSender.send(event.getPayload());
            event.markPublished(Instant.now());
        } catch (RuntimeException exception) {
            event.recordFailure(
                    exception.getMessage() == null ? exception.getClass().getSimpleName() : exception.getMessage(),
                    Instant.now());
            LOGGER.error("Failed to publish enrichment outcome {}; it will be retried", event.getId(), exception);
        }
        return true;
    }
}
