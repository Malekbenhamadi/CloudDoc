package com.clouddoc.processing.services;

import com.clouddoc.processing.dto.CompanyAnalyticsResponse;
import com.clouddoc.processing.dto.CompanyAnalyticsResponse.CategoryExpenseSummary;
import com.clouddoc.processing.dto.CompanyAnalyticsResponse.CurrencyAmount;
import com.clouddoc.processing.dto.CompanyAnalyticsResponse.MonthlyExpenseTrend;
import com.clouddoc.processing.dto.TextractAnalysisSnapshot;
import com.clouddoc.processing.dto.TextractAnalysisSnapshot.ExpenseDocumentSnapshot;
import com.clouddoc.processing.dto.TextractAnalysisSnapshot.ExpenseFieldSnapshot;
import com.clouddoc.processing.entities.ExpenseExtractionResult;
import com.clouddoc.processing.entities.ProcessingJob;
import com.clouddoc.processing.entities.ProcessingJobStatus;
import com.clouddoc.processing.entities.ReviewDecision;
import com.clouddoc.processing.entities.ValidationStatus;
import com.clouddoc.processing.repositories.ExpenseExtractionResultRepository;
import com.clouddoc.processing.repositories.ProcessingJobRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Currency;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;

@Service
public class CompanyAnalyticsService {

    private static final List<String> TOTAL_FIELD_TYPES = List.of("TOTAL", "AMOUNT_DUE", "INVOICE_TOTAL");
    private static final String UNCATEGORIZED = "UNCATEGORIZED";

    private final ProcessingJobRepository jobRepository;
    private final ExpenseExtractionResultRepository resultRepository;
    private final CompanyAccessService companyAccessService;
    private final DeterministicInvoiceValidator validator;
    private final ObjectMapper objectMapper;

    public CompanyAnalyticsService(
            ProcessingJobRepository jobRepository,
            ExpenseExtractionResultRepository resultRepository,
            CompanyAccessService companyAccessService,
            DeterministicInvoiceValidator validator,
            ObjectMapper objectMapper
    ) {
        this.jobRepository = jobRepository;
        this.resultRepository = resultRepository;
        this.companyAccessService = companyAccessService;
        this.validator = validator;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public CompanyAnalyticsResponse getCompanyAnalytics(
            UUID companyId,
            LocalDate requestedFrom,
            LocalDate requestedTo,
            Jwt jwt
    ) {
        companyAccessService.requireCompanyMember(jwt, companyId);
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        LocalDate defaultFrom = today.minusMonths(12);
        LocalDate from = requestedFrom == null ? defaultFrom : requestedFrom;
        LocalDate to = requestedTo == null ? today : requestedTo;
        if (from.isAfter(to)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "`from` must be on or before `to`");
        }

        Instant startInclusive = from.atStartOfDay().toInstant(ZoneOffset.UTC);
        Instant endExclusive = to.plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC);
        List<ProcessingJob> jobs = jobRepository
                .findAllByCompanyIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtAsc(
                        companyId, startInclusive, endExclusive);

        Map<UUID, ProcessingJob> jobsById = new HashMap<>();
        jobs.forEach(job -> jobsById.put(job.getId(), job));
        List<ExpenseExtractionResult> results = resultRepository
                .findAllByCompanyIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtAsc(
                        companyId, startInclusive, endExclusive);
        jobRepository.findAllById(results.stream()
                        .map(ExpenseExtractionResult::getProcessingJobId)
                        .distinct()
                        .toList())
                .forEach(job -> jobsById.put(job.getId(), job));

        AnalyticsTotals totals = aggregate(results, jobsById);
        BigDecimal averageProcessingTimeSeconds = averageProcessingTimeSeconds(jobs);
        return new CompanyAnalyticsResponse(
                from,
                to,
                jobs.size(),
                jobs.stream().filter(job -> job.getStatus() == ProcessingJobStatus.COMPLETED).count(),
                jobs.stream().filter(job -> job.getStatus() == ProcessingJobStatus.REVIEW_REQUIRED).count(),
                jobs.stream().filter(job -> job.getStatus() == ProcessingJobStatus.FAILED).count(),
                totals.expenseCount(),
                currencyAmounts(totals.totalsByCurrency()),
                categorySummaries(totals.byCategory()),
                monthlyTrends(totals.byMonth()),
                averageProcessingTimeSeconds);
    }

    private AnalyticsTotals aggregate(
            List<ExpenseExtractionResult> results,
            Map<UUID, ProcessingJob> jobsById
    ) {
        Map<String, BigDecimal> totalsByCurrency = new TreeMap<>();
        Map<String, CategoryTotals> byCategory = new TreeMap<>();
        Map<YearMonth, Map<String, BigDecimal>> byMonth = new TreeMap<>();
        long expenseCount = 0;

        for (ExpenseExtractionResult result : results) {
            ProcessingJob job = jobsById.get(result.getProcessingJobId());
            if (!isRecorded(result, job)) {
                continue;
            }
            Optional<RecordedExpense> expense = readRecordedExpense(result);
            if (expense.isEmpty()) {
                continue;
            }

            RecordedExpense recordedExpense = expense.get();
            expenseCount++;
            totalsByCurrency.merge(recordedExpense.currency(), recordedExpense.amount(), BigDecimal::add);
            String category = job.getEnrichmentCategory() == null ? UNCATEGORIZED : job.getEnrichmentCategory();
            byCategory.computeIfAbsent(category, ignored -> new CategoryTotals())
                    .add(recordedExpense.currency(), recordedExpense.amount());
            YearMonth month = YearMonth.from(result.getCreatedAt().atZone(ZoneOffset.UTC));
            byMonth.computeIfAbsent(month, ignored -> new TreeMap<>())
                    .merge(recordedExpense.currency(), recordedExpense.amount(), BigDecimal::add);
        }
        return new AnalyticsTotals(expenseCount, totalsByCurrency, byCategory, byMonth);
    }

    private boolean isRecorded(ExpenseExtractionResult result, ProcessingJob job) {
        return job != null
                && job.getStatus() == ProcessingJobStatus.COMPLETED
                && (result.getValidationStatus() == ValidationStatus.VALID
                        || result.getReviewDecision() == ReviewDecision.APPROVED);
    }

    private Optional<RecordedExpense> readRecordedExpense(ExpenseExtractionResult result) {
        TextractAnalysisSnapshot snapshot;
        try {
            snapshot = objectMapper.readValue(result.getCurrentResultJson(), TextractAnalysisSnapshot.class);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Could not read a stored extraction for analytics", exception);
        }
        if (snapshot.expenseDocuments() == null || snapshot.expenseDocuments().isEmpty()) {
            return Optional.empty();
        }
        ExpenseDocumentSnapshot document = snapshot.expenseDocuments().get(0);
        List<ExpenseFieldSnapshot> fields = document.summaryFields() == null
                ? List.of()
                : document.summaryFields();
        ExpenseFieldSnapshot total = findField(fields, TOTAL_FIELD_TYPES);
        String currencyCode = findCurrency(fields);
        if (total == null || currencyCode == null) {
            return Optional.empty();
        }
        try {
            currencyCode = Currency.getInstance(currencyCode.trim().toUpperCase(Locale.ROOT)).getCurrencyCode();
        } catch (IllegalArgumentException exception) {
            return Optional.empty();
        }
        String normalizedCurrencyCode = currencyCode;
        return validator.parseAmount(total.value(), currencyCode)
                .map(amount -> new RecordedExpense(normalizedCurrencyCode, amount));
    }

    private ExpenseFieldSnapshot findField(List<ExpenseFieldSnapshot> fields, List<String> types) {
        return fields.stream()
                .filter(field -> field.fieldType() != null)
                .filter(field -> types.contains(field.fieldType().toUpperCase(Locale.ROOT)))
                .filter(field -> field.value() != null && !field.value().isBlank())
                .findFirst()
                .orElse(null);
    }

    private String findCurrency(List<ExpenseFieldSnapshot> fields) {
        return fields.stream()
                .map(ExpenseFieldSnapshot::currencyCode)
                .filter(currency -> currency != null && !currency.isBlank())
                .map(String::trim)
                .findFirst()
                .orElseGet(() -> fields.stream()
                        .filter(field -> "CURRENCY".equalsIgnoreCase(field.fieldType()))
                        .map(ExpenseFieldSnapshot::value)
                        .filter(value -> value != null && !value.isBlank())
                        .map(String::trim)
                        .findFirst()
                        .orElse(null));
    }

    private BigDecimal averageProcessingTimeSeconds(List<ProcessingJob> jobs) {
        List<Long> durationsMillis = jobs.stream()
                .filter(job -> job.getCompletedAt() != null)
                .map(job -> Duration.between(job.getCreatedAt(), job.getCompletedAt()).toMillis())
                .filter(duration -> duration >= 0)
                .toList();
        if (durationsMillis.isEmpty()) {
            return null;
        }
        long totalMillis = durationsMillis.stream().mapToLong(Long::longValue).sum();
        return BigDecimal.valueOf(totalMillis)
                .divide(BigDecimal.valueOf(durationsMillis.size() * 1000L), 2, RoundingMode.HALF_UP);
    }

    private List<CurrencyAmount> currencyAmounts(Map<String, BigDecimal> amounts) {
        return amounts.entrySet().stream()
                .map(entry -> new CurrencyAmount(entry.getKey(), entry.getValue()))
                .toList();
    }

    private List<CategoryExpenseSummary> categorySummaries(Map<String, CategoryTotals> categories) {
        return categories.entrySet().stream()
                .map(entry -> new CategoryExpenseSummary(
                        entry.getKey(),
                        entry.getValue().expenseCount,
                        currencyAmounts(entry.getValue().amountByCurrency)))
                .toList();
    }

    private List<MonthlyExpenseTrend> monthlyTrends(Map<YearMonth, Map<String, BigDecimal>> monthlyAmounts) {
        List<MonthlyExpenseTrend> trends = new ArrayList<>();
        monthlyAmounts.forEach((month, amounts) -> amounts.forEach((currency, amount) ->
                trends.add(new MonthlyExpenseTrend(month.toString(), currency, amount))));
        return List.copyOf(trends);
    }

    private record RecordedExpense(String currency, BigDecimal amount) {
    }

    private record AnalyticsTotals(
            long expenseCount,
            Map<String, BigDecimal> totalsByCurrency,
            Map<String, CategoryTotals> byCategory,
            Map<YearMonth, Map<String, BigDecimal>> byMonth
    ) {
    }

    private static class CategoryTotals {
        private long expenseCount;
        private final Map<String, BigDecimal> amountByCurrency = new TreeMap<>();

        private void add(String currency, BigDecimal amount) {
            expenseCount++;
            amountByCurrency.merge(currency, amount, BigDecimal::add);
        }
    }
}
