package com.clouddoc.document.storage;

import java.time.Instant;
import java.util.Map;

public record PresignedUpload(String url, Instant expiresAt, Map<String, String> requiredHeaders) {
}
