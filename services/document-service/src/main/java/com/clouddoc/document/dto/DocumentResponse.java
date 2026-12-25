package com.clouddoc.document.dto;

import com.clouddoc.document.entities.DocumentStatus;
import com.clouddoc.document.entities.DocumentType;

import java.time.Instant;
import java.util.UUID;

public record DocumentResponse(
        UUID id,
        UUID companyId,
        String originalFilename,
        String mimeType,
        long fileSize,
        DocumentType documentType,
        DocumentStatus status,
        Instant createdAt
) {
}
