package com.clouddoc.processing.controllers;

import com.clouddoc.processing.dto.ProcessingStatusResponse;
import com.clouddoc.processing.services.ProcessingStatusService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/companies/{companyId}/documents/{documentId}/processing-status")
public class ProcessingStatusController {

    private final ProcessingStatusService statusService;

    public ProcessingStatusController(ProcessingStatusService statusService) {
        this.statusService = statusService;
    }

    @GetMapping
    public ProcessingStatusResponse getStatus(
            @PathVariable UUID companyId,
            @PathVariable UUID documentId,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return statusService.getStatus(companyId, documentId, jwt);
    }
}
