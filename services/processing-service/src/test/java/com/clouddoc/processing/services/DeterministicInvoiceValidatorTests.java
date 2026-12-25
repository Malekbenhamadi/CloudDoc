package com.clouddoc.processing.services;

import com.clouddoc.processing.dto.TextractAnalysisSnapshot;
import com.clouddoc.processing.entities.ExpenseExtractionResult;
import com.clouddoc.processing.entities.TextractResultStatus;
import com.clouddoc.processing.entities.ValidationStatus;
import com.clouddoc.processing.repositories.ExpenseExtractionResultRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.any;

class DeterministicInvoiceValidatorTests {

    private final ExpenseExtractionResultRepository resultRepository =
            mock(ExpenseExtractionResultRepository.class);
    private final DeterministicInvoiceValidator validator =
            new DeterministicInvoiceValidator(resultRepository, new ObjectMapper(), 80);

    @BeforeEach
    void returnNoExistingInvoicesByDefault() {
        when(resultRepository.findAllByCompanyIdAndDocumentIdNotOrderByCreatedAtDesc(
                any(UUID.class),
                any(UUID.class))).thenReturn(List.of());
    }

    @Test
    void allowsArithmeticVarianceUpToOneMinorCurrencyUnit() {
        assertEquals(ValidationStatus.VALID, validator.validate(
                invoice("100.01", "2024-01-02", 98.0),
                UUID.randomUUID(),
                UUID.randomUUID()).status());
    }

    @Test
    void requiresReviewWhenArithmeticVarianceExceedsOneMinorCurrencyUnit() {
        assertEquals(ValidationStatus.REVIEW_REQUIRED, validator.validate(
                invoice("100.02", "2024-01-02", 98.0),
                UUID.randomUUID(),
                UUID.randomUUID()).status());
    }

    @Test
    void marksInvalidDatesAndLowConfidenceValues() {
        assertEquals(ValidationStatus.INVALID, validator.validate(
                invoice("100.00", "not-a-date", 98.0),
                UUID.randomUUID(),
                UUID.randomUUID()).status());
        assertEquals(ValidationStatus.REVIEW_REQUIRED, validator.validate(
                invoice("100.00", "2024-01-02", 79.9),
                UUID.randomUUID(),
                UUID.randomUUID()).status());
    }

    @Test
    void reportsMissingRequiredFieldsAndUnparseableAmounts() {
        assertEquals(ValidationStatus.REVIEW_REQUIRED, validator.validate(
                new TextractAnalysisSnapshot("1.0", 1, List.of()),
                UUID.randomUUID(),
                UUID.randomUUID()).status());
        assertEquals(ValidationStatus.INVALID, validator.validate(
                invoice("100 dollars", "2024-01-02", 98.0),
                UUID.randomUUID(),
                UUID.randomUUID()).status());
    }

    @Test
    void flagsAnExistingInvoiceWithTheSameVendorAndNumberAsAPossibleDuplicate() throws Exception {
        UUID companyId = UUID.randomUUID();
        UUID currentDocumentId = UUID.randomUUID();
        TextractAnalysisSnapshot existing = invoice("100.00", "2024-01-02", 98.0);
        ExpenseExtractionResult existingResult = new ExpenseExtractionResult(
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                companyId,
                "textract-job-existing",
                "1.0",
                1,
                new ObjectMapper().writeValueAsString(existing),
                TextractResultStatus.SUCCEEDED,
                ValidationStatus.VALID,
                "[]",
                Instant.now());
        when(resultRepository.findAllByCompanyIdAndDocumentIdNotOrderByCreatedAtDesc(
                companyId,
                currentDocumentId)).thenReturn(List.of(existingResult));

        assertEquals(ValidationStatus.REVIEW_REQUIRED, validator.validate(
                existing,
                companyId,
                currentDocumentId).status());
    }

    private TextractAnalysisSnapshot invoice(String total, String date, double confidence) {
        return new TextractAnalysisSnapshot(
                "1.0",
                1,
                List.of(new TextractAnalysisSnapshot.ExpenseDocumentSnapshot(
                        1,
                        List.of(
                                field("VENDOR_NAME", "Acme Ltd", null, confidence),
                                field("INVOICE_RECEIPT_DATE", date, null, confidence),
                                field("INVOICE_RECEIPT_ID", "INV-001", null, confidence),
                                field("CURRENCY", "USD", null, confidence),
                                field("SUBTOTAL", "90.00", "USD", confidence),
                                field("TAX", "10.00", "USD", confidence),
                                field("TOTAL", total, "USD", confidence)),
                        List.of(),
                        List.of())));
    }

    private TextractAnalysisSnapshot.ExpenseFieldSnapshot field(
            String type,
            String value,
            String currencyCode,
            double confidence
    ) {
        return new TextractAnalysisSnapshot.ExpenseFieldSnapshot(
                type,
                type,
                confidence,
                value,
                confidence,
                currencyCode,
                currencyCode == null ? null : confidence,
                1,
                false);
    }
}
