package com.clouddoc.processing.services;

import com.clouddoc.processing.dto.FinancialValidationIssue;
import com.clouddoc.processing.dto.FinancialValidationReport;
import com.clouddoc.processing.dto.TextractAnalysisSnapshot;
import com.clouddoc.processing.dto.TextractAnalysisSnapshot.ExpenseDocumentSnapshot;
import com.clouddoc.processing.dto.TextractAnalysisSnapshot.ExpenseFieldSnapshot;
import com.clouddoc.processing.entities.ExpenseExtractionResult;
import com.clouddoc.processing.entities.ValidationStatus;
import com.clouddoc.processing.repositories.ExpenseExtractionResultRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Currency;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class DeterministicInvoiceValidator {

    private static final List<String> VENDOR_TYPES = List.of("VENDOR_NAME", "VENDOR");
    private static final List<String> DATE_TYPES = List.of("INVOICE_RECEIPT_DATE", "INVOICE_DATE");
    private static final List<String> NUMBER_TYPES = List.of("INVOICE_RECEIPT_ID", "INVOICE_NUMBER");
    private static final List<String> TOTAL_TYPES = List.of("TOTAL", "AMOUNT_DUE", "INVOICE_TOTAL");
    private static final List<String> SUBTOTAL_TYPES = List.of("SUBTOTAL");
    private static final List<String> TAX_TYPES = List.of("TAX", "TOTAL_TAX");
    private static final List<DateTimeFormatter> DATE_FORMATS = List.of(
            DateTimeFormatter.ISO_LOCAL_DATE,
            DateTimeFormatter.ofPattern("M/d/uuuu", Locale.US).withResolverStyle(java.time.format.ResolverStyle.STRICT),
            DateTimeFormatter.ofPattern("d/M/uuuu", Locale.UK).withResolverStyle(java.time.format.ResolverStyle.STRICT),
            DateTimeFormatter.ofPattern("M-d-uuuu", Locale.US).withResolverStyle(java.time.format.ResolverStyle.STRICT),
            DateTimeFormatter.ofPattern("d-M-uuuu", Locale.UK).withResolverStyle(java.time.format.ResolverStyle.STRICT),
            DateTimeFormatter.ofPattern("MMM d, uuuu", Locale.US).withResolverStyle(java.time.format.ResolverStyle.STRICT),
            DateTimeFormatter.ofPattern("MMMM d, uuuu", Locale.US).withResolverStyle(java.time.format.ResolverStyle.STRICT),
            DateTimeFormatter.ofPattern("d MMMM uuuu", Locale.UK).withResolverStyle(java.time.format.ResolverStyle.STRICT),
            DateTimeFormatter.ofPattern("d MMM uuuu", Locale.UK).withResolverStyle(java.time.format.ResolverStyle.STRICT));

    private final ExpenseExtractionResultRepository extractionResultRepository;
    private final ObjectMapper objectMapper;
    private final double confidenceThreshold;

    public DeterministicInvoiceValidator(
            ExpenseExtractionResultRepository extractionResultRepository,
            ObjectMapper objectMapper,
            @Value("${validation.confidence-threshold:80}") double confidenceThreshold
    ) {
        this.extractionResultRepository = extractionResultRepository;
        this.objectMapper = objectMapper;
        if (confidenceThreshold < 0 || confidenceThreshold > 100) {
            throw new IllegalArgumentException("Confidence threshold must be between 0 and 100");
        }
        this.confidenceThreshold = confidenceThreshold;
    }

    public FinancialValidationReport validate(
            TextractAnalysisSnapshot snapshot,
            UUID companyId,
            UUID excludedDocumentId
    ) {
        List<FinancialValidationIssue> issues = new ArrayList<>();
        List<ExpenseFieldSnapshot> fields = fields(snapshot);
        ExpenseFieldSnapshot vendor = firstField(fields, VENDOR_TYPES);
        ExpenseFieldSnapshot invoiceDate = firstField(fields, DATE_TYPES);
        ExpenseFieldSnapshot invoiceNumber = firstField(fields, NUMBER_TYPES);
        ExpenseFieldSnapshot total = firstField(fields, TOTAL_TYPES);
        ExpenseFieldSnapshot subtotal = firstField(fields, SUBTOTAL_TYPES);
        ExpenseFieldSnapshot tax = firstField(fields, TAX_TYPES);
        String currencyCode = findCurrency(fields);

        requireValue(vendor, "VENDOR_NAME", "Vendor", issues);
        requireValue(invoiceDate, "INVOICE_RECEIPT_DATE", "Invoice date", issues);
        requireValue(total, "TOTAL", "Total", issues);
        if (currencyCode == null) {
            add(issues, "MISSING_REQUIRED_FIELD", "CURRENCY", "Currency is required");
        }

        if (invoiceDate != null && hasValue(invoiceDate) && !isValidDate(invoiceDate.value())) {
            add(issues, "INVALID_DATE", "INVOICE_RECEIPT_DATE", "Invoice date is not in a supported date format");
        }

        for (ExpenseFieldSnapshot field : fields) {
            if (hasValue(field) && !field.manuallyCorrected()
                    && (field.valueConfidence() == null || field.valueConfidence() < confidenceThreshold)) {
                add(issues, "LOW_CONFIDENCE", field.fieldType(),
                        "Extraction confidence is below " + confidenceThreshold + "%");
            }
        }

        if (currencyCode != null) {
            try {
                Currency.getInstance(currencyCode.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException exception) {
                add(issues, "INVALID_CURRENCY", "CURRENCY", "Currency must be a supported ISO 4217 code");
            }
        }
        detectCurrencyConflicts(fields, issues);
        validateAmounts(total, subtotal, tax, currencyCode, issues);
        detectDuplicate(snapshot, companyId, excludedDocumentId, vendor, invoiceDate, invoiceNumber, total, currencyCode, issues);

        ValidationStatus status = issues.stream().anyMatch(issue -> issue.code().startsWith("INVALID_"))
                ? ValidationStatus.INVALID
                : issues.isEmpty() ? ValidationStatus.VALID : ValidationStatus.REVIEW_REQUIRED;
        return new FinancialValidationReport(status, List.copyOf(issues));
    }

    private void validateAmounts(
            ExpenseFieldSnapshot total,
            ExpenseFieldSnapshot subtotal,
            ExpenseFieldSnapshot tax,
            String currencyCode,
            List<FinancialValidationIssue> issues
    ) {
        Optional<BigDecimal> totalAmount = amount(total, currencyCode);
        if (total != null && hasValue(total) && totalAmount.isEmpty()) {
            add(issues, "INVALID_AMOUNT", "TOTAL", "Total is not a parseable amount");
        }
        Optional<BigDecimal> subtotalAmount = amount(subtotal, currencyCode);
        Optional<BigDecimal> taxAmount = amount(tax, currencyCode);
        if (subtotal != null && hasValue(subtotal) && subtotalAmount.isEmpty()) {
            add(issues, "INVALID_AMOUNT", "SUBTOTAL", "Subtotal is not a parseable amount");
        }
        if (tax != null && hasValue(tax) && taxAmount.isEmpty()) {
            add(issues, "INVALID_AMOUNT", "TAX", "Tax is not a parseable amount");
        }
        if (totalAmount.isEmpty() || subtotalAmount.isEmpty() || taxAmount.isEmpty()
                || currencyCode == null) {
            return;
        }

        try {
            int fractionDigits = Currency.getInstance(currencyCode.trim().toUpperCase(Locale.ROOT))
                    .getDefaultFractionDigits();
            if (fractionDigits < 0) {
                add(issues, "UNSUPPORTED_CURRENCY_PRECISION", "CURRENCY",
                        "Currency precision is not available for arithmetic validation");
                return;
            }
            BigDecimal tolerance = BigDecimal.ONE.movePointLeft(fractionDigits);
            BigDecimal difference = subtotalAmount.get().add(taxAmount.get()).subtract(totalAmount.get()).abs();
            if (difference.compareTo(tolerance) > 0) {
                add(issues, "TOTAL_MISMATCH", "TOTAL",
                        "Subtotal plus tax differs from total by more than one minor currency unit");
            }
        } catch (IllegalArgumentException exception) {
            // Invalid currency was already recorded as a validation issue.
        }
    }

    private void detectCurrencyConflicts(List<ExpenseFieldSnapshot> fields, List<FinancialValidationIssue> issues) {
        List<String> fieldCurrencies = fields.stream()
                .map(ExpenseFieldSnapshot::currencyCode)
                .filter(code -> code != null && !code.isBlank())
                .map(code -> code.trim().toUpperCase(Locale.ROOT))
                .toList();
        List<String> explicitCurrencies = fields.stream()
                .filter(field -> "CURRENCY".equalsIgnoreCase(field.fieldType()))
                .filter(this::hasValue)
                .map(field -> field.value().trim().toUpperCase(Locale.ROOT))
                .toList();
        Set<String> currencies = new java.util.HashSet<>(fieldCurrencies);
        currencies.addAll(explicitCurrencies);
        if (currencies.size() > 1) {
            add(issues, "CURRENCY_MISMATCH", "CURRENCY",
                    "Extracted financial fields contain inconsistent currencies");
        }
    }

    private void detectDuplicate(
            TextractAnalysisSnapshot snapshot,
            UUID companyId,
            UUID excludedDocumentId,
            ExpenseFieldSnapshot vendor,
            ExpenseFieldSnapshot invoiceDate,
            ExpenseFieldSnapshot invoiceNumber,
            ExpenseFieldSnapshot total,
            String currencyCode,
            List<FinancialValidationIssue> issues
    ) {
        if (vendor == null || !hasValue(vendor)) {
            return;
        }
        String normalizedVendor = normalize(vendor.value());
        String normalizedNumber = invoiceNumber == null ? "" : normalize(invoiceNumber.value());
        String normalizedDate = normalizeDate(invoiceDate);
        Optional<BigDecimal> currentTotal = amount(total, currencyCode);

        for (ExpenseExtractionResult existing : extractionResultRepository
                .findAllByCompanyIdAndDocumentIdNotOrderByCreatedAtDesc(companyId, excludedDocumentId)) {
            try {
                TextractAnalysisSnapshot existingSnapshot = objectMapper.readValue(
                        existing.getCurrentResultJson(),
                        TextractAnalysisSnapshot.class);
                List<ExpenseFieldSnapshot> existingFields = fields(existingSnapshot);
                ExpenseFieldSnapshot existingVendor = firstField(existingFields, VENDOR_TYPES);
                if (existingVendor == null || !normalizedVendor.equals(normalize(existingVendor.value()))) {
                    continue;
                }

                ExpenseFieldSnapshot existingNumber = firstField(existingFields, NUMBER_TYPES);
                if (!normalizedNumber.isBlank()
                        && existingNumber != null
                        && normalizedNumber.equals(normalize(existingNumber.value()))) {
                    add(issues, "POSSIBLE_DUPLICATE_INVOICE", "INVOICE_RECEIPT_ID",
                            "Another document from this company has the same vendor and invoice number");
                    return;
                }

                ExpenseFieldSnapshot existingDate = firstField(existingFields, DATE_TYPES);
                ExpenseFieldSnapshot existingTotal = firstField(existingFields, TOTAL_TYPES);
                String existingCurrency = findCurrency(existingFields);
                if ((normalizedNumber.isBlank() || existingNumber == null || !hasValue(existingNumber))
                        && !normalizedDate.isBlank()
                        && normalizedDate.equals(normalizeDate(existingDate))
                        && currentTotal.isPresent()
                        && currentTotal.equals(amount(existingTotal, existingCurrency))
                        && currencyCode != null
                        && currencyCode.trim().equalsIgnoreCase(
                                existingCurrency == null ? "" : existingCurrency.trim())) {
                    add(issues, "POSSIBLE_DUPLICATE_INVOICE", "INVOICE_RECEIPT_DATE",
                            "Another document from this company has the same vendor, date, and total");
                    return;
                }
            } catch (JsonProcessingException exception) {
                throw new IllegalStateException(
                        "Could not read a stored extraction result during duplicate validation", exception);
            }
        }
    }

    private List<ExpenseFieldSnapshot> fields(TextractAnalysisSnapshot snapshot) {
        return snapshot.expenseDocuments().stream()
                .flatMap(document -> java.util.stream.Stream.concat(
                        document.summaryFields().stream(),
                        document.lineItemGroups().stream()
                                .flatMap(group -> group.lineItems().stream())
                                .flatMap(List::stream)))
                .toList();
    }

    private ExpenseFieldSnapshot firstField(List<ExpenseFieldSnapshot> fields, List<String> allowedTypes) {
        return fields.stream()
                .filter(field -> field.fieldType() != null)
                .filter(field -> allowedTypes.contains(field.fieldType().toUpperCase(Locale.ROOT)))
                .filter(this::hasValue)
                .findFirst()
                .orElse(null);
    }

    private String findCurrency(List<ExpenseFieldSnapshot> fields) {
        return fields.stream()
                .map(ExpenseFieldSnapshot::currencyCode)
                .filter(code -> code != null && !code.isBlank())
                .map(String::trim)
                .findFirst()
                .orElseGet(() -> fields.stream()
                        .filter(field -> "CURRENCY".equalsIgnoreCase(field.fieldType()))
                        .filter(this::hasValue)
                        .map(ExpenseFieldSnapshot::value)
                        .findFirst()
                        .orElse(null));
    }

    private void requireValue(
            ExpenseFieldSnapshot field,
            String fieldType,
            String label,
            List<FinancialValidationIssue> issues
    ) {
        if (field == null) {
            add(issues, "MISSING_REQUIRED_FIELD", fieldType, label + " is required");
        }
    }

    private boolean isValidDate(String value) {
        for (DateTimeFormatter formatter : DATE_FORMATS) {
            try {
                LocalDate.parse(value.trim(), formatter);
                return true;
            } catch (DateTimeParseException ignored) {
                continue;
            }
        }
        return false;
    }

    private String normalizeDate(ExpenseFieldSnapshot field) {
        if (field == null || !hasValue(field)) {
            return "";
        }
        for (DateTimeFormatter formatter : DATE_FORMATS) {
            try {
                return LocalDate.parse(field.value().trim(), formatter).toString();
            } catch (DateTimeParseException ignored) {
                continue;
            }
        }
        return normalize(field.value());
    }

    private Optional<BigDecimal> amount(ExpenseFieldSnapshot field, String currencyCode) {
        if (field == null || !hasValue(field)) {
            return Optional.empty();
        }
        int fractionDigits = fractionDigits(currencyCode);
        String value = field.value().trim();
        if (currencyCode != null && !currencyCode.isBlank()) {
            value = value.replaceAll(
                    "(?i)\\b" + Pattern.quote(currencyCode.trim()) + "\\b",
                    "");
        }
        value = value.replaceAll("[\\p{Sc}\\s]", "");
        boolean negative = value.startsWith("(") && value.endsWith(")");
        if (value.contains("(") != value.contains(")")) {
            return Optional.empty();
        }
        value = value.replace("(", "").replace(")", "");
        if (!value.matches("[+\\-]?\\d[\\d,.]*")) {
            return Optional.empty();
        }
        int comma = value.lastIndexOf(',');
        int dot = value.lastIndexOf('.');
        if (comma >= 0 && dot >= 0) {
            char decimalSeparator = comma > dot ? ',' : '.';
            char groupingSeparator = decimalSeparator == ',' ? '.' : ',';
            value = value.replace(String.valueOf(groupingSeparator), "");
            if (decimalSeparator == ',') {
                value = value.replace(',', '.');
            }
        } else if (comma >= 0) {
            value = normalizeSingleSeparator(value, ',', fractionDigits);
        } else if (dot >= 0) {
            value = normalizeSingleSeparator(value, '.', fractionDigits);
        }
        try {
            BigDecimal parsed = new BigDecimal(value);
            return Optional.of(negative ? parsed.negate() : parsed);
        } catch (NumberFormatException exception) {
            return Optional.empty();
        }
    }

    public Optional<BigDecimal> parseAmount(String value, String currencyCode) {
        if (value == null || value.isBlank()) {
            return Optional.empty();
        }
        ExpenseFieldSnapshot field = new ExpenseFieldSnapshot(
                "TOTAL", "TOTAL", null, value, null, currencyCode, null, null, false);
        return amount(field, currencyCode);
    }

    private int fractionDigits(String currencyCode) {
        if (currencyCode == null || currencyCode.isBlank()) {
            return 2;
        }
        try {
            return Math.max(Currency.getInstance(currencyCode.trim().toUpperCase(Locale.ROOT))
                    .getDefaultFractionDigits(), 0);
        } catch (IllegalArgumentException exception) {
            return 2;
        }
    }

    private String normalizeSingleSeparator(String value, char separator, int fractionDigits) {
        int lastSeparator = value.lastIndexOf(separator);
        String trailing = value.substring(lastSeparator + 1);
        boolean fractionPart = trailing.length() > 0 && trailing.length() <= fractionDigits;
        boolean grouping = !fractionPart && trailing.length() == 3
                && value.substring(0, lastSeparator).matches("[+\\-]?\\d{1,3}(?:"
                + Pattern.quote(String.valueOf(separator)) + "\\d{3})*");
        if (grouping) {
            return value.replace(String.valueOf(separator), "");
        }
        return separator == ',' ? value.replace(',', '.') : value;
    }

    private boolean hasValue(ExpenseFieldSnapshot field) {
        return field != null && field.value() != null && !field.value().isBlank();
    }

    private String normalize(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    private void add(List<FinancialValidationIssue> issues, String code, String field, String message) {
        if (issues.stream().noneMatch(issue -> issue.code().equals(code) && Objects.equals(issue.field(), field))) {
            issues.add(new FinancialValidationIssue(code, field, message));
        }
    }
}
