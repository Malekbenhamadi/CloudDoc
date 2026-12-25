package com.clouddoc.processing.controllers;

import com.clouddoc.processing.dto.CorrectionRequest;
import com.clouddoc.processing.dto.ProcessingResultResponse;
import com.clouddoc.processing.dto.ReviewAuditResponse;
import com.clouddoc.processing.dto.ReviewDecisionRequest;
import com.clouddoc.processing.services.ProcessingResultReviewService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/companies/{companyId}/documents/{documentId}/processing-result")
public class ProcessingResultController {

    private final ProcessingResultReviewService reviewService;

    public ProcessingResultController(ProcessingResultReviewService reviewService) {
        this.reviewService = reviewService;
    }

    @GetMapping
    public ProcessingResultResponse get(
            @PathVariable UUID companyId,
            @PathVariable UUID documentId,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return reviewService.get(companyId, documentId, jwt);
    }

    @GetMapping("/review-history")
    public List<ReviewAuditResponse> history(
            @PathVariable UUID companyId,
            @PathVariable UUID documentId,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return reviewService.history(companyId, documentId, jwt);
    }

    @PatchMapping("/corrections")
    public ProcessingResultResponse correct(
            @PathVariable UUID companyId,
            @PathVariable UUID documentId,
            @Valid @RequestBody CorrectionRequest request,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return reviewService.correct(companyId, documentId, request, jwt);
    }

    @PostMapping("/review")
    public ProcessingResultResponse decide(
            @PathVariable UUID companyId,
            @PathVariable UUID documentId,
            @Valid @RequestBody ReviewDecisionRequest request,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return reviewService.decide(companyId, documentId, request, jwt);
    }
}
