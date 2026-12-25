package com.clouddoc.processing.entities;

public enum ProcessingJobStatus {
    QUEUED,
    PROCESSING,
    VALIDATING,
    ENRICHING,
    COMPLETED,
    REVIEW_REQUIRED,
    FAILED,
    REJECTED
}
