package com.clouddoc.processing.dto;

public record TextractCompletionNotification(
        String jobId,
        String status,
        String api,
        String statusMessage
) {
}
