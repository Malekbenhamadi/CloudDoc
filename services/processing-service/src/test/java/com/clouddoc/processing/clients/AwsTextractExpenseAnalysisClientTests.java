package com.clouddoc.processing.clients;

import org.junit.jupiter.api.Test;
import software.amazon.awssdk.services.textract.TextractClient;
import software.amazon.awssdk.services.textract.model.StartExpenseAnalysisRequest;
import software.amazon.awssdk.services.textract.model.StartExpenseAnalysisResponse;
import software.amazon.awssdk.services.textract.model.GetExpenseAnalysisRequest;
import software.amazon.awssdk.services.textract.model.GetExpenseAnalysisResponse;
import software.amazon.awssdk.services.textract.model.JobStatus;
import software.amazon.awssdk.services.textract.model.ExpenseDocument;
import software.amazon.awssdk.services.textract.model.ExpenseField;
import software.amazon.awssdk.services.textract.model.ExpenseType;
import software.amazon.awssdk.services.textract.model.ExpenseDetection;
import software.amazon.awssdk.services.textract.model.ExpenseCurrency;
import org.mockito.ArgumentCaptor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AwsTextractExpenseAnalysisClientTests {

    @Test
    void startsExpenseAnalysisForTheExpectedS3ObjectWithAnIdempotencyToken() {
        TextractClient textractClient = mock(TextractClient.class);
        when(textractClient.startExpenseAnalysis(any(StartExpenseAnalysisRequest.class)))
                .thenReturn(StartExpenseAnalysisResponse.builder().jobId("analysis-job-123").build());
        AwsTextractExpenseAnalysisClient client = new AwsTextractExpenseAnalysisClient(textractClient);

        String jobId = client.startExpenseAnalysis(
                "clouddoc-documents",
                "companies/company-1/documents/document-1/original",
                "processing-job-1",
                "processing-job-1",
                "arn:aws:sns:us-east-1:123456789012:completion",
                "arn:aws:iam::123456789012:role/textract");

        assertEquals("analysis-job-123", jobId);
        ArgumentCaptor<StartExpenseAnalysisRequest> requestCaptor =
                ArgumentCaptor.forClass(StartExpenseAnalysisRequest.class);
        verify(textractClient).startExpenseAnalysis(requestCaptor.capture());
        StartExpenseAnalysisRequest request = requestCaptor.getValue();
        assertEquals("clouddoc-documents", request.documentLocation().s3Object().bucket());
        assertEquals(
                "companies/company-1/documents/document-1/original",
                request.documentLocation().s3Object().name());
        assertEquals("processing-job-1", request.clientRequestToken());
        assertEquals("processing-job-1", request.jobTag());
        assertEquals("arn:aws:sns:us-east-1:123456789012:completion", request.notificationChannel().snsTopicArn());
        assertEquals("arn:aws:iam::123456789012:role/textract", request.notificationChannel().roleArn());
    }

    @Test
    void rejectsTextractResponsesWithoutAJobId() {
        TextractClient textractClient = mock(TextractClient.class);
        when(textractClient.startExpenseAnalysis(any(StartExpenseAnalysisRequest.class)))
                .thenReturn(StartExpenseAnalysisResponse.builder().build());
        AwsTextractExpenseAnalysisClient client = new AwsTextractExpenseAnalysisClient(textractClient);

        assertThrows(IllegalStateException.class, () -> client.startExpenseAnalysis(
                "clouddoc-documents",
                "companies/company-1/documents/document-1/original",
                "processing-job-1",
                "processing-job-1",
                "arn:aws:sns:us-east-1:123456789012:completion",
                "arn:aws:iam::123456789012:role/textract"));
    }

    @Test
    void retrievesEveryExpenseAnalysisPageAndBuildsACombinedSnapshot() {
        TextractClient textractClient = mock(TextractClient.class);
        when(textractClient.getExpenseAnalysis(any(GetExpenseAnalysisRequest.class)))
                .thenReturn(GetExpenseAnalysisResponse.builder()
                        .jobStatus(JobStatus.SUCCEEDED)
                        .analyzeExpenseModelVersion("1.0")
                        .documentMetadata(metadata -> metadata.pages(2))
                        .expenseDocuments(ExpenseDocument.builder()
                                .expenseIndex(1)
                                .summaryFields(ExpenseField.builder()
                                        .type(ExpenseType.builder().text("TOTAL").build())
                                        .labelDetection(ExpenseDetection.builder()
                                                .text("Total")
                                                .confidence(99f)
                                                .build())
                                        .valueDetection(ExpenseDetection.builder()
                                                .text("125.00")
                                                .confidence(98f)
                                                .build())
                                        .currency(ExpenseCurrency.builder()
                                                .code("USD")
                                                .confidence(97f)
                                                .build())
                                        .build())
                                .build())
                        .nextToken("next-page")
                        .build())
                .thenReturn(GetExpenseAnalysisResponse.builder()
                        .jobStatus(JobStatus.SUCCEEDED)
                        .analyzeExpenseModelVersion("1.0")
                        .documentMetadata(metadata -> metadata.pages(2))
                        .build());
        AwsTextractExpenseAnalysisClient client = new AwsTextractExpenseAnalysisClient(textractClient);

        var snapshot = client.getExpenseAnalysis("analysis-job-123");

        assertEquals(2, snapshot.pageCount());
        assertEquals("1.0", snapshot.modelVersion());
        assertEquals("TOTAL", snapshot.expenseDocuments().get(0).summaryFields().get(0).fieldType());
        assertEquals("125.00", snapshot.expenseDocuments().get(0).summaryFields().get(0).value());
        assertEquals("USD", snapshot.expenseDocuments().get(0).summaryFields().get(0).currencyCode());
        ArgumentCaptor<GetExpenseAnalysisRequest> requestCaptor =
                ArgumentCaptor.forClass(GetExpenseAnalysisRequest.class);
        verify(textractClient, org.mockito.Mockito.times(2)).getExpenseAnalysis(requestCaptor.capture());
        assertEquals(20, requestCaptor.getAllValues().get(0).maxResults());
        assertEquals("next-page", requestCaptor.getAllValues().get(1).nextToken());
    }
}
