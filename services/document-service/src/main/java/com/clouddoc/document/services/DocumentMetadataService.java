package com.clouddoc.document.services;

import com.clouddoc.document.dto.CreateDocumentRequest;
import com.clouddoc.document.dto.DocumentDownloadResponse;
import com.clouddoc.document.dto.DocumentResponse;
import com.clouddoc.document.dto.DocumentUploadResponse;
import com.clouddoc.document.entities.DocumentMetadata;
import com.clouddoc.document.entities.DocumentStatus;
import com.clouddoc.document.entities.DocumentType;
import com.clouddoc.document.repositories.DocumentMetadataRepository;
import com.clouddoc.document.repositories.DocumentOutboxEventRepository;
import com.clouddoc.document.storage.DocumentObjectStorage;
import com.clouddoc.document.storage.PresignedDownload;
import com.clouddoc.document.storage.PresignedUpload;
import com.clouddoc.document.storage.StoredObjectMetadata;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Service
public class DocumentMetadataService {

    private final DocumentMetadataRepository documentMetadataRepository;
    private final DocumentOutboxEventRepository documentOutboxEventRepository;
    private final CompanyAccessService companyAccessService;
    private final DocumentObjectStorage documentObjectStorage;
    private final DocumentOutboxService documentOutboxService;

    public DocumentMetadataService(
            DocumentMetadataRepository documentMetadataRepository,
            DocumentOutboxEventRepository documentOutboxEventRepository,
            CompanyAccessService companyAccessService,
            DocumentObjectStorage documentObjectStorage,
            DocumentOutboxService documentOutboxService
    ) {
        this.documentMetadataRepository = documentMetadataRepository;
        this.documentOutboxEventRepository = documentOutboxEventRepository;
        this.companyAccessService = companyAccessService;
        this.documentObjectStorage = documentObjectStorage;
        this.documentOutboxService = documentOutboxService;
    }

    @Transactional
    public DocumentUploadResponse create(UUID companyId, CreateDocumentRequest request, Jwt jwt) {
        companyAccessService.requireDocumentCreationPermission(jwt, companyId);
        UUID documentId = UUID.randomUUID();
        String mimeType = request.mimeType().toLowerCase(Locale.ROOT);
        String s3Key = objectKey(companyId, documentId);
        DocumentMetadata document = new DocumentMetadata(
                documentId,
                companyId,
                s3Key,
                request.originalFilename().trim(),
                mimeType,
                request.fileSize(),
                request.documentType(),
                DocumentStatus.REGISTERED,
                Instant.now());
        DocumentMetadata savedDocument = documentMetadataRepository.save(document);
        PresignedUpload upload = documentObjectStorage.createPresignedUpload(
                s3Key,
                mimeType,
                request.fileSize());
        return new DocumentUploadResponse(
                toResponse(savedDocument),
                upload.url(),
                upload.expiresAt(),
                upload.requiredHeaders());
    }

    @Transactional
    public DocumentResponse completeUpload(UUID companyId, UUID documentId, Jwt jwt) {
        companyAccessService.requireDocumentCreationPermission(jwt, companyId);
        DocumentMetadata document = documentMetadataRepository.findByIdAndCompanyId(documentId, companyId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Document not found"));

        if (document.getStatus() == DocumentStatus.UPLOADED) {
            return toResponse(document);
        }

        Optional<StoredObjectMetadata> uploadedObject = documentObjectStorage.headObject(document.getS3Key());
        if (uploadedObject.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Document upload is not present in storage");
        }

        StoredObjectMetadata storedObject = uploadedObject.get();
        if (storedObject.contentLength() != document.getFileSize()
                || !document.getMimeType().equalsIgnoreCase(storedObject.contentType())) {
            documentObjectStorage.deleteObject(document.getS3Key());
            throw new ResponseStatusException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "Uploaded object does not match registered metadata");
        }

        document.markUploaded();
        documentOutboxService.recordUploaded(document);
        return toResponse(document);
    }

    @Transactional(readOnly = true)
    public List<DocumentResponse> list(
            UUID companyId,
            LocalDate from,
            LocalDate to,
            DocumentStatus status,
            DocumentType documentType,
            Jwt jwt
    ) {
        companyAccessService.requireCompanyMember(jwt, companyId);
        if (from != null && to != null && from.isAfter(to)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "`from` must be on or before `to`");
        }
        Instant fromInclusive = from == null ? null : from.atStartOfDay().toInstant(ZoneOffset.UTC);
        Instant toExclusive = null;
        if (to != null) {
            try {
                toExclusive = to.plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC);
            } catch (DateTimeException exception) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "`to` is outside the supported range");
            }
        }
        return documentMetadataRepository.searchByCompany(
                        companyId, fromInclusive, toExclusive, status, documentType).stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public DocumentResponse get(UUID companyId, UUID documentId, Jwt jwt) {
        companyAccessService.requireCompanyMember(jwt, companyId);
        DocumentMetadata document = documentMetadataRepository.findByIdAndCompanyId(documentId, companyId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Document not found"));
        return toResponse(document);
    }

    @Transactional(readOnly = true)
    public DocumentDownloadResponse createPresignedDownload(UUID companyId, UUID documentId, Jwt jwt) {
        companyAccessService.requireCompanyMember(jwt, companyId);
        DocumentMetadata document = documentMetadataRepository.findByIdAndCompanyId(documentId, companyId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Document not found"));
        if (document.getStatus() != DocumentStatus.UPLOADED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Document is not available for download");
        }
        PresignedDownload download = documentObjectStorage.createPresignedDownload(document.getS3Key());
        return new DocumentDownloadResponse(download.url(), download.expiresAt());
    }

    @Transactional
    public void delete(UUID companyId, UUID documentId, Jwt jwt) {
        companyAccessService.requireDocumentDeletionPermission(jwt, companyId);
        DocumentMetadata document = documentMetadataRepository.findByIdAndCompanyId(documentId, companyId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Document not found"));
        if (document.getStatus() == DocumentStatus.REGISTERED
                && document.getCreatedAt().plus(DocumentObjectStorage.UPLOAD_URL_LIFETIME).isAfter(Instant.now())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Document cannot be deleted while its upload URL is still valid");
        }
        documentOutboxEventRepository.deleteAllByDocumentId(documentId);
        documentObjectStorage.deleteObject(document.getS3Key());
        documentMetadataRepository.delete(document);
    }

    private DocumentResponse toResponse(DocumentMetadata document) {
        return new DocumentResponse(
                document.getId(),
                document.getCompanyId(),
                document.getOriginalFilename(),
                document.getMimeType(),
                document.getFileSize(),
                document.getDocumentType(),
                document.getStatus(),
                document.getCreatedAt());
    }

    private String objectKey(UUID companyId, UUID documentId) {
        return "companies/" + companyId + "/documents/" + documentId + "/original";
    }
}
