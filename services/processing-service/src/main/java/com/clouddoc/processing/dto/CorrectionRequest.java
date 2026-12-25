package com.clouddoc.processing.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;

public record CorrectionRequest(
        @NotEmpty @Size(max = 50) List<@Valid FieldCorrectionRequest> corrections,
        @NotBlank @Size(max = 1000) String reason
) {
}
