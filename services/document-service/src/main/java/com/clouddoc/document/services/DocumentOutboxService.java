package com.clouddoc.document.services;

import com.clouddoc.contracts.events.DocumentUploadedEvent;
import com.clouddoc.document.entities.DocumentMetadata;
import com.clouddoc.document.entities.DocumentOutboxEvent;
import com.clouddoc.document.repositories.DocumentOutboxEventRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.UUID;

@Service
public class DocumentOutboxService {

    private final DocumentOutboxEventRepository outboxEventRepository;
    private final ObjectMapper objectMapper;

    public DocumentOutboxService(
            DocumentOutboxEventRepository outboxEventRepository,
            ObjectMapper objectMapper
    ) {
        this.outboxEventRepository = outboxEventRepository;
        this.objectMapper = objectMapper;
    }

    public void recordUploaded(DocumentMetadata document) {
        UUID eventId = UUID.randomUUID();
        Instant uploadedAt = Instant.now();
        DocumentUploadedEvent event = DocumentUploadedEvent.documentUploaded(
                eventId,
                document.getId(),
                document.getCompanyId(),
                document.getS3Key(),
                document.getMimeType(),
                document.getFileSize(),
                document.getDocumentType().name(),
                uploadedAt);
        try {
            outboxEventRepository.save(new DocumentOutboxEvent(
                    eventId,
                    document.getId(),
                    event.eventType(),
                    objectMapper.writeValueAsString(event),
                    uploadedAt));
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Could not serialize document-uploaded event", exception);
        }
    }
}
