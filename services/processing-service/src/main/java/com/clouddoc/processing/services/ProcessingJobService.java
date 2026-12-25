package com.clouddoc.processing.services;

import com.clouddoc.contracts.events.DocumentUploadedEvent;
import com.clouddoc.processing.entities.ProcessingJob;
import com.clouddoc.processing.entities.ProcessingJobStatus;
import com.clouddoc.processing.repositories.ProcessingJobRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

@Service
public class ProcessingJobService {

    private final ProcessingJobRepository processingJobRepository;
    private final ProcessingStatusService processingStatusService;

    public ProcessingJobService(
            ProcessingJobRepository processingJobRepository,
            ProcessingStatusService processingStatusService
    ) {
        this.processingJobRepository = processingJobRepository;
        this.processingStatusService = processingStatusService;
    }

    @Transactional
    public void enqueue(DocumentUploadedEvent event) {
        if (!DocumentUploadedEvent.DOCUMENT_UPLOADED.equals(event.eventType())) {
            throw new IllegalArgumentException("Unsupported document event type");
        }
        if (event.eventId() == null || event.documentId() == null || event.companyId() == null
                || event.s3Key() == null || event.s3Key().isBlank()
                || event.mimeType() == null || event.mimeType().isBlank()
                || event.fileSize() <= 0
                || event.documentType() == null || event.documentType().isBlank()
                || event.uploadedAt() == null) {
            throw new IllegalArgumentException("Document uploaded event is missing required fields");
        }
        if (processingJobRepository.existsByEventId(event.eventId())
                || processingJobRepository.existsByDocumentId(event.documentId())) {
            return;
        }

        ProcessingJob job = processingJobRepository.save(new ProcessingJob(
                UUID.randomUUID(),
                event.eventId(),
                event.documentId(),
                event.companyId(),
                event.s3Key(),
                ProcessingJobStatus.QUEUED,
                Instant.now()));
        processingStatusService.recordInitialStatus(job);
    }
}
