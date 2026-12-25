package com.clouddoc.document.dto;

import java.time.Instant;

public record DocumentDownloadResponse(String downloadUrl, Instant expiresAt) {
}
