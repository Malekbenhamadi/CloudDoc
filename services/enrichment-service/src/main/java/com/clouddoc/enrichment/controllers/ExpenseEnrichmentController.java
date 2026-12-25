package com.clouddoc.enrichment.controllers;

import com.clouddoc.enrichment.dto.ExpenseEnrichmentResponse;
import com.clouddoc.enrichment.services.ExpenseEnrichmentService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/companies/{companyId}/documents/{documentId}/enrichment")
public class ExpenseEnrichmentController {

    private final ExpenseEnrichmentService enrichmentService;

    public ExpenseEnrichmentController(ExpenseEnrichmentService enrichmentService) {
        this.enrichmentService = enrichmentService;
    }

    @GetMapping
    public ExpenseEnrichmentResponse get(
            @PathVariable UUID companyId,
            @PathVariable UUID documentId,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return enrichmentService.get(companyId, documentId, jwt);
    }
}
