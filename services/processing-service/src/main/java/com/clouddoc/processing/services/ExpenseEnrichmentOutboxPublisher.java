package com.clouddoc.processing.services;

import com.clouddoc.processing.entities.ExpenseEnrichmentOutboxEvent;
import com.clouddoc.processing.messaging.ExpenseEnrichmentMessageSender;
import com.clouddoc.processing.repositories.ExpenseEnrichmentOutboxEventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@Service
public class ExpenseEnrichmentOutboxPublisher {

    private static final Logger LOGGER = LoggerFactory.getLogger(ExpenseEnrichmentOutboxPublisher.class);

    private final ExpenseEnrichmentOutboxEventRepository outboxRepository;
    private final ExpenseEnrichmentMessageSender messageSender;

    public ExpenseEnrichmentOutboxPublisher(
            ExpenseEnrichmentOutboxEventRepository outboxRepository,
            ExpenseEnrichmentMessageSender messageSender
    ) {
        this.outboxRepository = outboxRepository;
        this.messageSender = messageSender;
    }

    @Transactional
    public boolean publishNext() {
        List<ExpenseEnrichmentOutboxEvent> pendingEvents = outboxRepository.findPendingForUpdate(
                Instant.now(),
                PageRequest.of(0, 1));
        if (pendingEvents.isEmpty()) {
            return false;
        }
        ExpenseEnrichmentOutboxEvent event = pendingEvents.get(0);
        try {
            messageSender.send(event.getPayload());
            event.markPublished(Instant.now());
        } catch (RuntimeException exception) {
            event.recordFailure(
                    exception.getMessage() == null ? exception.getClass().getSimpleName() : exception.getMessage(),
                    Instant.now());
            LOGGER.error("Failed to publish expense enrichment event {}; it will be retried", event.getId(), exception);
        }
        return true;
    }
}
