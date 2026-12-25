package com.clouddoc.processing.services;

import com.clouddoc.contracts.events.ProcessingStatusChangedEvent;
import com.clouddoc.processing.entities.ProcessingJob;
import com.clouddoc.processing.entities.ProcessingJobStatus;
import com.clouddoc.processing.entities.ReviewDecision;
import com.clouddoc.processing.entities.ValidationStatus;
import com.clouddoc.processing.entities.ProcessingStatusOutboxEvent;
import com.clouddoc.processing.repositories.ProcessingStatusOutboxEventRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.UUID;

@Service
public class ProcessingStatusOutboxService {

    private final ProcessingStatusOutboxEventRepository outboxRepository;
    private final ObjectMapper objectMapper;

    public ProcessingStatusOutboxService(
            ProcessingStatusOutboxEventRepository outboxRepository,
            ObjectMapper objectMapper
    ) {
        this.outboxRepository = outboxRepository;
        this.objectMapper = objectMapper;
    }

    public void recordStatusChange(
            ProcessingJob job,
            ProcessingJobStatus previousStatus,
            ValidationStatus validationStatus,
            ReviewDecision reviewDecision
    ) {
        Instant changedAt = job.getStatusChangedAt();
        ProcessingStatusChangedEvent event = new ProcessingStatusChangedEvent(
                ProcessingStatusChangedEvent.PROCESSING_STATUS_CHANGED,
                UUID.randomUUID(),
                job.getId(),
                job.getDocumentId(),
                job.getCompanyId(),
                previousStatus == null ? null : previousStatus.name(),
                job.getStatus().name(),
                validationStatus == null ? null : validationStatus.name(),
                reviewDecision == null ? null : reviewDecision.name(),
                job.getEnrichmentStatus().name(),
                changedAt);
        try {
            outboxRepository.save(new ProcessingStatusOutboxEvent(
                    event.eventId(),
                    job.getId(),
                    event.eventType(),
                    objectMapper.writeValueAsString(event),
                    changedAt));
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Could not serialize processing status event", exception);
        }
    }
}
