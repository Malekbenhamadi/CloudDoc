package com.clouddoc.processing.services;

import com.clouddoc.processing.entities.ProcessingStatusOutboxEvent;
import com.clouddoc.processing.messaging.ProcessingStatusMessageSender;
import com.clouddoc.processing.repositories.ProcessingStatusOutboxEventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@Service
public class ProcessingStatusOutboxPublisher {

    private static final Logger LOGGER = LoggerFactory.getLogger(ProcessingStatusOutboxPublisher.class);

    private final ProcessingStatusOutboxEventRepository outboxRepository;
    private final ProcessingStatusMessageSender messageSender;

    public ProcessingStatusOutboxPublisher(
            ProcessingStatusOutboxEventRepository outboxRepository,
            ProcessingStatusMessageSender messageSender
    ) {
        this.outboxRepository = outboxRepository;
        this.messageSender = messageSender;
    }

    @Transactional
    public boolean publishNext() {
        List<ProcessingStatusOutboxEvent> pendingEvents = outboxRepository.findPendingForUpdate(
                Instant.now(),
                PageRequest.of(0, 1));
        if (pendingEvents.isEmpty()) {
            return false;
        }
        ProcessingStatusOutboxEvent event = pendingEvents.get(0);
        try {
            messageSender.send(event.getPayload());
            event.markPublished(Instant.now());
        } catch (RuntimeException exception) {
            event.recordFailure(
                    exception.getMessage() == null ? exception.getClass().getSimpleName() : exception.getMessage(),
                    Instant.now());
            LOGGER.error("Failed to publish processing status event {}; it will be retried", event.getId(), exception);
        }
        return true;
    }
}
