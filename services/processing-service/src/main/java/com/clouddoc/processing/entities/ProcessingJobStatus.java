package com.clouddoc.processing.entities;

public enum ProcessingJobStatus {
    QUEUED,
    PROCESSING,
    VALIDATING,
    COMPLETED,
    REVIEW_REQUIRED,
    FAILED,
    REJECTED
}
