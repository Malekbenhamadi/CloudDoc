package com.clouddoc.processing.dto;

import com.clouddoc.processing.entities.ValidationStatus;

import java.util.List;

public record FinancialValidationReport(ValidationStatus status, List<FinancialValidationIssue> issues) {
}
