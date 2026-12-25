package com.clouddoc.processing.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record FieldCorrectionRequest(
        @NotNull @Min(0) Integer expenseIndex,
        @NotBlank String fieldType,
        @NotBlank String value,
        String currencyCode,
        @Min(0) Integer lineItemGroupIndex,
        @Min(0) Integer lineItemIndex
) {
}
