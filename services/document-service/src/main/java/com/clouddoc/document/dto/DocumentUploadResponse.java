package com.clouddoc.document.dto;

import java.time.Instant;
import java.util.Map;

public record DocumentUploadResponse(
        DocumentResponse document,
        String uploadUrl,
        Instant expiresAt,
        Map<String, String> requiredHeaders
) {
}
