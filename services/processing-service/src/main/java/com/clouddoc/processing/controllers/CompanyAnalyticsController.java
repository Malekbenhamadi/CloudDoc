package com.clouddoc.processing.controllers;

import com.clouddoc.processing.dto.CompanyAnalyticsResponse;
import com.clouddoc.processing.services.CompanyAnalyticsService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/companies/{companyId}/analytics")
public class CompanyAnalyticsController {

    private final CompanyAnalyticsService analyticsService;

    public CompanyAnalyticsController(CompanyAnalyticsService analyticsService) {
        this.analyticsService = analyticsService;
    }

    @GetMapping
    public CompanyAnalyticsResponse getCompanyAnalytics(
            @PathVariable UUID companyId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return analyticsService.getCompanyAnalytics(companyId, from, to, jwt);
    }
}
