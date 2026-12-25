package com.clouddoc.document.dto;

import com.clouddoc.document.entities.DocumentType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record CreateDocumentRequest(
        @NotBlank @Size(max = 255) String originalFilename,
        @NotBlank @Pattern(regexp = "(?i)^(application/pdf|image/png|image/jpeg)$") String mimeType,
        @Positive long fileSize,
        @NotNull DocumentType documentType
) {
}
