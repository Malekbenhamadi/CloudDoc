package com.clouddoc.document.services;

import com.clouddoc.document.entities.DocumentOutboxEvent;
import com.clouddoc.document.messaging.OutboxMessageSender;
import com.clouddoc.document.repositories.DocumentOutboxEventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@Service
public class DocumentOutboxPublisher {

    private static final Logger LOGGER = LoggerFactory.getLogger(DocumentOutboxPublisher.class);

    private final DocumentOutboxEventRepository outboxEventRepository;
    private final OutboxMessageSender outboxMessageSender;

    public DocumentOutboxPublisher(
            DocumentOutboxEventRepository outboxEventRepository,
            OutboxMessageSender outboxMessageSender
    ) {
        this.outboxEventRepository = outboxEventRepository;
        this.outboxMessageSender = outboxMessageSender;
    }

    @Transactional
    public boolean publishNext() {
        Instant now = Instant.now();
        List<DocumentOutboxEvent> pendingEvents = outboxEventRepository.findPendingForUpdate(
                now,
                PageRequest.of(0, 1));
        if (pendingEvents.isEmpty()) {
            return false;
        }

        DocumentOutboxEvent event = pendingEvents.get(0);
        try {
            outboxMessageSender.send(event.getPayload());
            event.markPublished(Instant.now());
        } catch (RuntimeException exception) {
            event.recordFailure(
                    exception.getMessage() == null ? exception.getClass().getSimpleName() : exception.getMessage(),
                    Instant.now());
            LOGGER.error("Failed to publish outbox event {}; it will be retried", event.getId(), exception);
        }
        return true;
    }
}
