package com.clouddoc.document.controllers;

import com.clouddoc.document.dto.CreateDocumentRequest;
import com.clouddoc.document.dto.DocumentDownloadResponse;
import com.clouddoc.document.dto.DocumentResponse;
import com.clouddoc.document.dto.DocumentUploadResponse;
import com.clouddoc.document.entities.DocumentStatus;
import com.clouddoc.document.entities.DocumentType;
import com.clouddoc.document.services.DocumentMetadataService;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/companies/{companyId}/documents")
public class DocumentController {

    private final DocumentMetadataService documentMetadataService;

    public DocumentController(DocumentMetadataService documentMetadataService) {
        this.documentMetadataService = documentMetadataService;
    }

    @PostMapping
    public ResponseEntity<DocumentUploadResponse> create(
            @PathVariable UUID companyId,
            @Valid @RequestBody CreateDocumentRequest request,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .cacheControl(CacheControl.noStore())
                .body(documentMetadataService.create(companyId, request, jwt));
    }

    @PostMapping("/{documentId}/complete-upload")
    public DocumentResponse completeUpload(
            @PathVariable UUID companyId,
            @PathVariable UUID documentId,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return documentMetadataService.completeUpload(companyId, documentId, jwt);
    }

    @GetMapping
    public List<DocumentResponse> list(
            @PathVariable UUID companyId,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @RequestParam(required = false) DocumentStatus status,
            @RequestParam(required = false) DocumentType type,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return documentMetadataService.list(companyId, from, to, status, type, jwt);
    }

    @GetMapping("/{documentId}")
    public DocumentResponse get(
            @PathVariable UUID companyId,
            @PathVariable UUID documentId,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return documentMetadataService.get(companyId, documentId, jwt);
    }

    @GetMapping("/{documentId}/download")
    public ResponseEntity<DocumentDownloadResponse> download(
            @PathVariable UUID companyId,
            @PathVariable UUID documentId,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(documentMetadataService.createPresignedDownload(companyId, documentId, jwt));
    }

    @DeleteMapping("/{documentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(
            @PathVariable UUID companyId,
            @PathVariable UUID documentId,
            @AuthenticationPrincipal Jwt jwt
    ) {
        documentMetadataService.delete(companyId, documentId, jwt);
    }
}
