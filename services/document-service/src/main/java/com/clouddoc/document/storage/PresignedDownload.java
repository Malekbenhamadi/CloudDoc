package com.clouddoc.document.storage;

import java.time.Instant;

public record PresignedDownload(String url, Instant expiresAt) {
}
