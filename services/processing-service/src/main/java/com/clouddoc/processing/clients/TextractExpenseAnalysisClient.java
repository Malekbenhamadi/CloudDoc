package com.clouddoc.processing.clients;

import com.clouddoc.processing.dto.TextractAnalysisSnapshot;

public interface TextractExpenseAnalysisClient {

    String startExpenseAnalysis(
            String bucket,
            String objectKey,
            String clientRequestToken,
            String jobTag,
            String completionTopicArn,
            String notificationRoleArn
    );

    TextractAnalysisSnapshot getExpenseAnalysis(String textractJobId);
}
