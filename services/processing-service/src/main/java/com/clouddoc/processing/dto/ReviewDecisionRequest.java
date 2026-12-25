package com.clouddoc.processing.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ReviewDecisionRequest(
        @NotNull ReviewAction action,
        @NotBlank @Size(max = 1000) String reason
) {
}
