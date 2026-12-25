package com.clouddoc.contracts.events;

import java.time.Instant;
import java.util.UUID;

public record DocumentUploadedEvent(
        String eventType,
        UUID eventId,
        UUID documentId,
        UUID companyId,
        String s3Key,
        String mimeType,
        long fileSize,
        String documentType,
        Instant uploadedAt
) {

    public static final String DOCUMENT_UPLOADED = "DOCUMENT_UPLOADED";

    public static DocumentUploadedEvent documentUploaded(
            UUID eventId,
            UUID documentId,
            UUID companyId,
            String s3Key,
            String mimeType,
            long fileSize,
            String documentType,
            Instant uploadedAt
    ) {
        return new DocumentUploadedEvent(
                DOCUMENT_UPLOADED,
                eventId,
                documentId,
                companyId,
                s3Key,
                mimeType,
                fileSize,
                documentType,
                uploadedAt);
    }
}
