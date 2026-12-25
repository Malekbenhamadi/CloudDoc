package com.clouddoc.processing.clients;

import com.clouddoc.processing.dto.TextractAnalysisSnapshot;
import com.clouddoc.processing.dto.TextractAnalysisSnapshot.BlockRelationshipSnapshot;
import com.clouddoc.processing.dto.TextractAnalysisSnapshot.BlockSnapshot;
import com.clouddoc.processing.dto.TextractAnalysisSnapshot.ExpenseDocumentSnapshot;
import com.clouddoc.processing.dto.TextractAnalysisSnapshot.ExpenseFieldSnapshot;
import com.clouddoc.processing.dto.TextractAnalysisSnapshot.LineItemGroupSnapshot;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.textract.TextractClient;
import software.amazon.awssdk.services.textract.model.Block;
import software.amazon.awssdk.services.textract.model.DocumentLocation;
import software.amazon.awssdk.services.textract.model.ExpenseDocument;
import software.amazon.awssdk.services.textract.model.ExpenseField;
import software.amazon.awssdk.services.textract.model.GetExpenseAnalysisRequest;
import software.amazon.awssdk.services.textract.model.GetExpenseAnalysisResponse;
import software.amazon.awssdk.services.textract.model.JobStatus;
import software.amazon.awssdk.services.textract.model.LineItemGroup;
import software.amazon.awssdk.services.textract.model.LineItemFields;
import software.amazon.awssdk.services.textract.model.NotificationChannel;
import software.amazon.awssdk.services.textract.model.S3Object;
import software.amazon.awssdk.services.textract.model.StartExpenseAnalysisRequest;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Component
@Profile("!test")
public class AwsTextractExpenseAnalysisClient implements TextractExpenseAnalysisClient {

    private final TextractClient textractClient;

    public AwsTextractExpenseAnalysisClient(TextractClient textractClient) {
        this.textractClient = textractClient;
    }

    @Override
    public String startExpenseAnalysis(
            String bucket,
            String objectKey,
            String clientRequestToken,
            String jobTag,
            String completionTopicArn,
            String notificationRoleArn
    ) {
        StartExpenseAnalysisRequest request = StartExpenseAnalysisRequest.builder()
                .documentLocation(DocumentLocation.builder()
                        .s3Object(S3Object.builder()
                                .bucket(bucket)
                                .name(objectKey)
                                .build())
                        .build())
                .notificationChannel(NotificationChannel.builder()
                        .snsTopicArn(completionTopicArn)
                        .roleArn(notificationRoleArn)
                        .build())
                .clientRequestToken(clientRequestToken)
                .jobTag(jobTag)
                .build();
        String jobId = textractClient.startExpenseAnalysis(request).jobId();
        if (jobId == null || jobId.isBlank()) {
            throw new IllegalStateException("Textract returned an empty analysis job ID");
        }
        return jobId;
    }

    @Override
    public TextractAnalysisSnapshot getExpenseAnalysis(String textractJobId) {
        List<GetExpenseAnalysisResponse> pages = new ArrayList<>();
        Set<String> seenTokens = new HashSet<>();
        String nextToken = null;
        do {
            GetExpenseAnalysisRequest.Builder request = GetExpenseAnalysisRequest.builder()
                    .jobId(textractJobId)
                    .maxResults(20);
            if (nextToken != null) {
                request.nextToken(nextToken);
            }

            GetExpenseAnalysisResponse response = textractClient.getExpenseAnalysis(request.build());
            if (response.jobStatus() != JobStatus.SUCCEEDED
                    && response.jobStatus() != JobStatus.PARTIAL_SUCCESS) {
                throw new IllegalStateException(
                        "Textract results are not ready; current status is " + response.jobStatusAsString());
            }
            pages.add(response);
            String returnedToken = response.nextToken();
            if (returnedToken != null && !returnedToken.isBlank() && !seenTokens.add(returnedToken)) {
                throw new IllegalStateException("Textract returned a repeated pagination token");
            }
            nextToken = returnedToken;
        } while (nextToken != null && !nextToken.isBlank());

        return toSnapshot(pages);
    }

    private TextractAnalysisSnapshot toSnapshot(List<GetExpenseAnalysisResponse> pages) {
        String modelVersion = null;
        int pageCount = 0;
        List<ExpenseDocumentSnapshot> expenseDocuments = new ArrayList<>();
        for (GetExpenseAnalysisResponse page : pages) {
            if (modelVersion == null) {
                modelVersion = page.analyzeExpenseModelVersion();
            }
            if (page.documentMetadata() != null && page.documentMetadata().pages() != null) {
                pageCount = Math.max(pageCount, page.documentMetadata().pages());
            }
            for (ExpenseDocument expenseDocument : page.expenseDocuments()) {
                expenseDocuments.add(toSnapshot(expenseDocument));
            }
        }
        return new TextractAnalysisSnapshot(modelVersion, pageCount, expenseDocuments);
    }

    private ExpenseDocumentSnapshot toSnapshot(ExpenseDocument expenseDocument) {
        List<ExpenseFieldSnapshot> summaryFields = expenseDocument.summaryFields().stream()
                .map(this::toSnapshot)
                .toList();
        List<LineItemGroupSnapshot> lineItemGroups = expenseDocument.lineItemGroups().stream()
                .map(this::toSnapshot)
                .toList();
        List<BlockSnapshot> blocks = expenseDocument.blocks().stream()
                .map(this::toSnapshot)
                .toList();
        return new ExpenseDocumentSnapshot(
                expenseDocument.expenseIndex(),
                summaryFields,
                lineItemGroups,
                blocks);
    }

    private LineItemGroupSnapshot toSnapshot(LineItemGroup group) {
        List<List<ExpenseFieldSnapshot>> lineItems = group.lineItems().stream()
                .map(LineItemFields::lineItemExpenseFields)
                .map(fields -> fields.stream().map(this::toSnapshot).toList())
                .toList();
        return new LineItemGroupSnapshot(group.lineItemGroupIndex(), lineItems);
    }

    private ExpenseFieldSnapshot toSnapshot(ExpenseField field) {
        var type = field.type();
        var label = field.labelDetection();
        var value = field.valueDetection();
        var currency = field.currency();
        return new ExpenseFieldSnapshot(
                type == null ? null : type.text(),
                label == null ? null : label.text(),
                label == null ? null : toDouble(label.confidence()),
                value == null ? null : value.text(),
                value == null ? null : toDouble(value.confidence()),
                currency == null ? null : currency.code(),
                currency == null ? null : toDouble(currency.confidence()),
                field.pageNumber(),
                false);
    }

    private BlockSnapshot toSnapshot(Block block) {
        List<BlockRelationshipSnapshot> relationships = block.relationships().stream()
                .map(relationship -> new BlockRelationshipSnapshot(
                        relationship.typeAsString(),
                        relationship.ids()))
                .toList();
        return new BlockSnapshot(
                block.id(),
                block.blockTypeAsString(),
                block.text(),
                toDouble(block.confidence()),
                block.page(),
                block.entityTypesAsStrings(),
                relationships);
    }

    private Double toDouble(Float value) {
        return value == null ? null : value.doubleValue();
    }
}
