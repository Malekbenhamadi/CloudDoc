package com.clouddoc.processing.services;

import com.clouddoc.processing.clients.TextractExpenseAnalysisClient;
import com.clouddoc.processing.entities.ProcessingJob;
import com.clouddoc.processing.entities.ProcessingJobStatus;
import com.clouddoc.processing.entities.TextractSubmissionStatus;
import com.clouddoc.processing.repositories.ProcessingJobRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@Service
public class TextractJobDispatcher {

    private static final Logger LOGGER = LoggerFactory.getLogger(TextractJobDispatcher.class);

    private final ProcessingJobRepository processingJobRepository;
    private final TextractExpenseAnalysisClient textractClient;
    private final String s3Bucket;
    private final String completionTopicArn;
    private final String notificationRoleArn;
    private final ProcessingStatusService processingStatusService;

    public TextractJobDispatcher(
            ProcessingJobRepository processingJobRepository,
            TextractExpenseAnalysisClient textractClient,
            @Value("${aws.s3.bucket}") String s3Bucket,
            @Value("${aws.textract.completion-topic-arn}") String completionTopicArn,
            @Value("${aws.textract.notification-role-arn}") String notificationRoleArn,
            ProcessingStatusService processingStatusService
    ) {
        this.processingJobRepository = processingJobRepository;
        this.textractClient = textractClient;
        this.s3Bucket = s3Bucket;
        this.completionTopicArn = completionTopicArn;
        this.notificationRoleArn = notificationRoleArn;
        this.processingStatusService = processingStatusService;
    }

    @Transactional
    public boolean startNextQueuedJob() {
        Instant now = Instant.now();
        List<ProcessingJob> queuedJobs = processingJobRepository.findDispatchableJobsForUpdate(
                ProcessingJobStatus.QUEUED,
                TextractSubmissionStatus.NOT_STARTED,
                now,
                PageRequest.of(0, 1));
        if (queuedJobs.isEmpty()) {
            return false;
        }

        ProcessingJob job = queuedJobs.get(0);
        try {
            String textractJobId = textractClient.startExpenseAnalysis(
                    s3Bucket,
                    job.getS3Key(),
                    job.getId().toString(),
                    job.getId().toString(),
                    completionTopicArn,
                    notificationRoleArn);
            if (textractJobId == null || textractJobId.isBlank()) {
                throw new IllegalStateException("Textract returned an empty analysis job ID");
            }
            job.markTextractSubmitted(textractJobId, Instant.now());
            processingStatusService.transition(job, ProcessingJobStatus.PROCESSING, null, null);
        } catch (RuntimeException exception) {
            String error = exception.getMessage() == null
                    ? exception.getClass().getSimpleName()
                    : exception.getMessage();
            job.recordTextractStartFailure(error, Instant.now());
            LOGGER.error("Failed to start Textract analysis for processing job {}; it will be retried",
                    job.getId(), exception);
        }
        return true;
    }
}
