package com.clouddoc.processing.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record CompanyAnalyticsResponse(
        LocalDate from,
        LocalDate to,
        long totalUploadedDocuments,
        long successfullyProcessedDocuments,
        long documentsRequiringReview,
        long failedProcessingJobs,
        long recordedExpenseCount,
        List<CurrencyAmount> totalRecordedExpenses,
        List<CategoryExpenseSummary> expensesByCategory,
        List<MonthlyExpenseTrend> monthlyExpenseTrends,
        BigDecimal averageProcessingTimeSeconds
) {

    public record CurrencyAmount(String currency, BigDecimal amount) {
    }

    public record CategoryExpenseSummary(
            String category,
            long expenseCount,
            List<CurrencyAmount> amountByCurrency
    ) {
    }

    public record MonthlyExpenseTrend(String month, String currency, BigDecimal amount) {
    }
}
