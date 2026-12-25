package com.clouddoc.processing.dto;

import java.util.List;

public record TextractAnalysisSnapshot(
        String modelVersion,
        int pageCount,
        List<ExpenseDocumentSnapshot> expenseDocuments
) {

    public record ExpenseDocumentSnapshot(
            int expenseIndex,
            List<ExpenseFieldSnapshot> summaryFields,
            List<LineItemGroupSnapshot> lineItemGroups,
            List<BlockSnapshot> blocks
    ) {
    }

    public record ExpenseFieldSnapshot(
            String fieldType,
            String label,
            Double labelConfidence,
            String value,
            Double valueConfidence,
            String currencyCode,
            Double currencyConfidence,
            Integer pageNumber,
            boolean manuallyCorrected
    ) {
    }

    public record LineItemGroupSnapshot(int groupIndex, List<List<ExpenseFieldSnapshot>> lineItems) {
    }

    public record BlockSnapshot(
            String id,
            String type,
            String text,
            Double confidence,
            Integer page,
            List<String> entityTypes,
            List<BlockRelationshipSnapshot> relationships
    ) {
    }

    public record BlockRelationshipSnapshot(String type, List<String> ids) {
    }
}
