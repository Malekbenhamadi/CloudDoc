package com.clouddoc.processing.handlers;

import com.clouddoc.processing.clients.TextractExpenseAnalysisClient;
import com.clouddoc.processing.dto.TextractCompletionNotification;
import com.clouddoc.processing.entities.TextractResultStatus;
import com.clouddoc.processing.services.TextractAnalysisCompletionService;
import org.springframework.stereotype.Component;

@Component
public class TextractCompletionHandler {

    private static final String EXPENSE_ANALYSIS_API = "StartExpenseAnalysis";

    private final TextractAnalysisCompletionService completionService;
    private final TextractExpenseAnalysisClient textractClient;

    public TextractCompletionHandler(
            TextractAnalysisCompletionService completionService,
            TextractExpenseAnalysisClient textractClient
    ) {
        this.completionService = completionService;
        this.textractClient = textractClient;
    }

    public void handle(TextractCompletionNotification notification) {
        if (!EXPENSE_ANALYSIS_API.equals(notification.api())) {
            throw new IllegalArgumentException("Unsupported Textract completion API");
        }
        if (notification.jobId() == null || notification.jobId().isBlank()) {
            throw new IllegalArgumentException("Textract completion notification has no job ID");
        }

        var processingJob = completionService.findJob(notification.jobId())
                .orElseThrow(() -> new IllegalStateException("No processing job exists for Textract job"));
        if (processingJob.getTextractResultStatus() != TextractResultStatus.PENDING) {
            return;
        }

        switch (notification.status() == null ? "" : notification.status()) {
            case "SUCCEEDED" -> retrieveAndPersist(notification.jobId(), TextractResultStatus.SUCCEEDED);
            case "PARTIAL_SUCCESS" -> retrieveAndPersist(notification.jobId(), TextractResultStatus.PARTIAL_SUCCESS);
            case "FAILED" -> completionService.markFailed(notification.jobId(), notification.statusMessage());
            default -> throw new IllegalArgumentException("Unsupported Textract completion status");
        }
    }

    private void retrieveAndPersist(String textractJobId, TextractResultStatus resultStatus) {
        if (!completionService.markValidating(textractJobId)) {
            return;
        }
        completionService.persistResults(
                textractJobId,
                resultStatus,
                textractClient.getExpenseAnalysis(textractJobId));
    }
}
