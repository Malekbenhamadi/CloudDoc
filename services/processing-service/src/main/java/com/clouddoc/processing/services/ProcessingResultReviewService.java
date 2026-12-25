package com.clouddoc.processing.services;

import com.clouddoc.processing.dto.CorrectionRequest;
import com.clouddoc.processing.dto.FinancialValidationIssue;
import com.clouddoc.processing.dto.FinancialValidationReport;
import com.clouddoc.processing.dto.FieldCorrectionRequest;
import com.clouddoc.processing.dto.ProcessingResultResponse;
import com.clouddoc.processing.dto.ReviewAction;
import com.clouddoc.processing.dto.ReviewAuditResponse;
import com.clouddoc.processing.dto.ReviewDecisionRequest;
import com.clouddoc.processing.dto.TextractAnalysisSnapshot;
import com.clouddoc.processing.dto.TextractAnalysisSnapshot.ExpenseDocumentSnapshot;
import com.clouddoc.processing.dto.TextractAnalysisSnapshot.ExpenseFieldSnapshot;
import com.clouddoc.processing.dto.TextractAnalysisSnapshot.LineItemGroupSnapshot;
import com.clouddoc.processing.entities.ExpenseExtractionResult;
import com.clouddoc.processing.entities.ExpenseReviewAuditEvent;
import com.clouddoc.processing.entities.ProcessingJob;
import com.clouddoc.processing.entities.ProcessingJobStatus;
import com.clouddoc.processing.entities.ReviewAuditAction;
import com.clouddoc.processing.entities.ReviewDecision;
import com.clouddoc.processing.entities.ValidationStatus;
import com.clouddoc.processing.repositories.ExpenseExtractionResultRepository;
import com.clouddoc.processing.repositories.ExpenseReviewAuditEventRepository;
import com.clouddoc.processing.repositories.ProcessingJobRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Currency;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

@Service
public class ProcessingResultReviewService {

    private static final Set<String> CORRECTABLE_FIELDS = Set.of(
            "VENDOR_NAME",
            "VENDOR",
            "INVOICE_RECEIPT_DATE",
            "INVOICE_DATE",
            "INVOICE_RECEIPT_ID",
            "INVOICE_NUMBER",
            "CURRENCY",
            "SUBTOTAL",
            "TAX",
            "TOTAL",
            "AMOUNT_DUE",
            "INVOICE_TOTAL",
            "ITEM",
            "DESCRIPTION",
            "QUANTITY",
            "PRICE",
            "UNIT_PRICE",
            "PRODUCT_CODE",
            "EXPENSE_ROW");
    private static final Set<String> CURRENCY_FIELDS = Set.of(
            "CURRENCY",
            "SUBTOTAL",
            "TAX",
            "TOTAL",
            "AMOUNT_DUE",
            "INVOICE_TOTAL",
            "PRICE",
            "UNIT_PRICE");

    private final ExpenseExtractionResultRepository resultRepository;
    private final ExpenseReviewAuditEventRepository auditRepository;
    private final ProcessingJobRepository jobRepository;
    private final CompanyAccessService companyAccessService;
    private final ProcessingStatusService processingStatusService;
    private final DeterministicInvoiceValidator validator;
    private final ObjectMapper objectMapper;

    public ProcessingResultReviewService(
            ExpenseExtractionResultRepository resultRepository,
            ExpenseReviewAuditEventRepository auditRepository,
            ProcessingJobRepository jobRepository,
            CompanyAccessService companyAccessService,
            ProcessingStatusService processingStatusService,
            DeterministicInvoiceValidator validator,
            ObjectMapper objectMapper
    ) {
        this.resultRepository = resultRepository;
        this.auditRepository = auditRepository;
        this.jobRepository = jobRepository;
        this.companyAccessService = companyAccessService;
        this.processingStatusService = processingStatusService;
        this.validator = validator;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public ProcessingResultResponse get(UUID companyId, UUID documentId, Jwt jwt) {
        companyAccessService.requireCompanyMember(jwt, companyId);
        return toResponse(findResult(companyId, documentId));
    }

    @Transactional(readOnly = true)
    public List<ReviewAuditResponse> history(UUID companyId, UUID documentId, Jwt jwt) {
        companyAccessService.requireCompanyMember(jwt, companyId);
        ExpenseExtractionResult result = findResult(companyId, documentId);
        return auditRepository.findAllByExtractionResultIdOrderByCreatedAtAsc(result.getId()).stream()
                .map(this::toAuditResponse)
                .toList();
    }

    @Transactional
    public ProcessingResultResponse correct(
            UUID companyId,
            UUID documentId,
            CorrectionRequest request,
            Jwt jwt
    ) {
        companyAccessService.requireReviewPermission(jwt, companyId);
        ExpenseExtractionResult result = findResultForUpdate(companyId, documentId);
        requirePendingDecision(result);
        String previousJson = result.getCurrentResultJson();
        TextractAnalysisSnapshot previousSnapshot = readSnapshot(previousJson);
        TextractAnalysisSnapshot correctedSnapshot = applyCorrections(previousSnapshot, request);
        String correctedJson = writeJson(correctedSnapshot);
        FinancialValidationReport report = validator.validate(correctedSnapshot, companyId, documentId);
        result.applyCorrection(correctedJson, report.status(), writeJson(report.issues()));
        ProcessingJob job = findJob(result);
        ProcessingJobStatus postCorrectionStatus = job.getStatus() == ProcessingJobStatus.COMPLETED
                && report.status() != ValidationStatus.VALID
                ? ProcessingJobStatus.REVIEW_REQUIRED
                : job.getStatus();
        processingStatusService.transition(
                job,
                postCorrectionStatus,
                report.status(),
                ReviewDecision.PENDING);
        auditRepository.save(new ExpenseReviewAuditEvent(
                UUID.randomUUID(),
                result.getId(),
                companyId,
                documentId,
                jwt.getSubject(),
                ReviewAuditAction.CORRECTION,
                request.reason().trim(),
                previousJson,
                correctedJson,
                Instant.now()));
        return toResponse(result);
    }

    @Transactional
    public ProcessingResultResponse decide(
            UUID companyId,
            UUID documentId,
            ReviewDecisionRequest request,
            Jwt jwt
    ) {
        companyAccessService.requireReviewPermission(jwt, companyId);
        ExpenseExtractionResult result = findResultForUpdate(companyId, documentId);
        requirePendingDecision(result);
        if (request.action() == ReviewAction.APPROVE
                && result.getValidationStatus() == ValidationStatus.INVALID) {
            throw new ResponseStatusException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "Invalid extraction data must be corrected before approval");
        }

        ReviewDecision decision = request.action() == ReviewAction.APPROVE
                ? ReviewDecision.APPROVED
                : ReviewDecision.REJECTED;
        ReviewAuditAction auditAction = request.action() == ReviewAction.APPROVE
                ? ReviewAuditAction.APPROVED
                : ReviewAuditAction.REJECTED;
        String currentJson = result.getCurrentResultJson();
        Instant now = Instant.now();
        result.recordDecision(decision, jwt.getSubject(), now);
        ProcessingJob job = findJob(result);
        processingStatusService.transition(
                job,
                decision == ReviewDecision.APPROVED ? ProcessingJobStatus.COMPLETED : ProcessingJobStatus.REJECTED,
                result.getValidationStatus(),
                decision);
        auditRepository.save(new ExpenseReviewAuditEvent(
                UUID.randomUUID(),
                result.getId(),
                companyId,
                documentId,
                jwt.getSubject(),
                auditAction,
                request.reason().trim(),
                currentJson,
                currentJson,
                now));
        return toResponse(result);
    }

    private ExpenseExtractionResult findResult(UUID companyId, UUID documentId) {
        return resultRepository.findByDocumentIdAndCompanyId(documentId, companyId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Processing result not found"));
    }

    private ExpenseExtractionResult findResultForUpdate(UUID companyId, UUID documentId) {
        return resultRepository.findForUpdateByDocumentIdAndCompanyId(documentId, companyId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Processing result not found"));
    }

    private ProcessingJob findJob(ExpenseExtractionResult result) {
        return jobRepository.findForUpdateById(result.getProcessingJobId())
                .orElseThrow(() -> new IllegalStateException("Processing job for result was not found"));
    }

    private void requirePendingDecision(ExpenseExtractionResult result) {
        if (result.getReviewDecision() != ReviewDecision.PENDING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Processing result has already been decided");
        }
        if (findJob(result).getStatus() == ProcessingJobStatus.ENRICHING) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Processing result cannot be reviewed until enrichment finishes");
        }
    }

    private TextractAnalysisSnapshot applyCorrections(
            TextractAnalysisSnapshot snapshot,
            CorrectionRequest request
    ) {
        Set<String> correctedFieldKeys = new HashSet<>();
        for (FieldCorrectionRequest correction : request.corrections()) {
            String fieldType = correction.fieldType().trim().toUpperCase(Locale.ROOT);
            if (!CORRECTABLE_FIELDS.contains(fieldType)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Field type cannot be corrected");
            }
            boolean hasLineItemGroup = correction.lineItemGroupIndex() != null;
            boolean hasLineItemIndex = correction.lineItemIndex() != null;
            if (hasLineItemGroup != hasLineItemIndex) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Both line item group and line item indexes are required for a line item correction");
            }
            String key = correction.expenseIndex()
                    + ":" + correction.lineItemGroupIndex()
                    + ":" + correction.lineItemIndex()
                    + ":" + fieldType;
            if (!correctedFieldKeys.add(key)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A field may be corrected only once per request");
            }
            if (correction.currencyCode() != null
                    && !correction.currencyCode().isBlank()
                    && !CURRENCY_FIELDS.contains(fieldType)) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Currency can only be set for currency or monetary fields");
            }
            validateCurrency(correction.currencyCode());
            long matchingExpenseDocuments = snapshot.expenseDocuments().stream()
                    .filter(document -> document.expenseIndex() == correction.expenseIndex())
                    .count();
            if (matchingExpenseDocuments != 1) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Expense document index must identify exactly one expense document");
            }
        }

        List<ExpenseDocumentSnapshot> documents = new ArrayList<>();
        for (ExpenseDocumentSnapshot document : snapshot.expenseDocuments()) {
            List<ExpenseFieldSnapshot> fields = new ArrayList<>(document.summaryFields());
            List<LineItemGroupSnapshot> groups = new ArrayList<>(document.lineItemGroups());
            for (FieldCorrectionRequest correction : request.corrections()) {
                if (document.expenseIndex() == correction.expenseIndex()) {
                    if (correction.lineItemGroupIndex() == null) {
                        applyCorrection(fields, correction);
                    } else {
                        applyLineItemCorrection(groups, correction);
                    }
                }
            }
            documents.add(new ExpenseDocumentSnapshot(
                    document.expenseIndex(),
                    List.copyOf(fields),
                    List.copyOf(groups),
                    document.blocks()));
        }
        return new TextractAnalysisSnapshot(snapshot.modelVersion(), snapshot.pageCount(), List.copyOf(documents));
    }

    private void applyLineItemCorrection(
            List<LineItemGroupSnapshot> groups,
            FieldCorrectionRequest correction
    ) {
        int groupPosition = -1;
        for (int index = 0; index < groups.size(); index++) {
            if (groups.get(index).groupIndex() == correction.lineItemGroupIndex()) {
                groupPosition = index;
                break;
            }
        }
        if (groupPosition < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Line item group index was not found");
        }

        LineItemGroupSnapshot group = groups.get(groupPosition);
        if (correction.lineItemIndex() >= group.lineItems().size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Line item index was not found");
        }
        List<List<ExpenseFieldSnapshot>> lineItems = new ArrayList<>(group.lineItems());
        List<ExpenseFieldSnapshot> fields = new ArrayList<>(lineItems.get(correction.lineItemIndex()));
        applyCorrection(fields, correction);
        lineItems.set(correction.lineItemIndex(), List.copyOf(fields));
        groups.set(groupPosition, new LineItemGroupSnapshot(group.groupIndex(), List.copyOf(lineItems)));
    }

    private void applyCorrection(List<ExpenseFieldSnapshot> fields, FieldCorrectionRequest correction) {
        String fieldType = correction.fieldType().trim().toUpperCase(Locale.ROOT);
        List<Integer> matchingIndexes = new ArrayList<>();
        for (int index = 0; index < fields.size(); index++) {
            if (fieldType.equalsIgnoreCase(fields.get(index).fieldType())) {
                matchingIndexes.add(index);
            }
        }
        if (matchingIndexes.size() > 1) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Multiple matching fields exist; correction by field type would be ambiguous");
        }
        if (matchingIndexes.isEmpty()) {
            fields.add(new ExpenseFieldSnapshot(
                    fieldType,
                    fieldType,
                    null,
                    correction.value().trim(),
                    null,
                    correction.currencyCode(),
                    null,
                    null,
                    true));
            return;
        }
        int index = matchingIndexes.get(0);
        ExpenseFieldSnapshot oldField = fields.get(index);
        fields.set(index, new ExpenseFieldSnapshot(
                oldField.fieldType(),
                oldField.label(),
                oldField.labelConfidence(),
                correction.value().trim(),
                null,
                correction.currencyCode() == null || correction.currencyCode().isBlank()
                        ? oldField.currencyCode()
                        : correction.currencyCode().trim().toUpperCase(Locale.ROOT),
                null,
                oldField.pageNumber(),
                true));
    }

    private void validateCurrency(String currencyCode) {
        if (currencyCode == null || currencyCode.isBlank()) {
            return;
        }
        try {
            Currency.getInstance(currencyCode.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Currency must be an ISO 4217 code");
        }
    }

    private TextractAnalysisSnapshot readSnapshot(String json) {
        try {
            return objectMapper.readValue(json, TextractAnalysisSnapshot.class);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Could not read the stored extraction snapshot", exception);
        }
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Could not serialize review data", exception);
        }
    }

    private ProcessingResultResponse toResponse(ExpenseExtractionResult result) {
        try {
            List<FinancialValidationIssue> issues = objectMapper.readValue(
                    result.getValidationIssuesJson(),
                    new TypeReference<>() {
                    });
            return new ProcessingResultResponse(
                    result.getId(),
                    result.getCompanyId(),
                    result.getDocumentId(),
                    result.getTextractJobId(),
                    result.getTextractResultStatus(),
                    result.getValidationStatus(),
                    issues,
                    result.getReviewDecision(),
                    objectMapper.readTree(result.getRawResultJson()),
                    objectMapper.readTree(result.getCurrentResultJson()),
                    result.getCreatedAt(),
                    result.getReviewedAt(),
                    result.getReviewedBy());
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Could not read stored processing result data", exception);
        }
    }

    private ReviewAuditResponse toAuditResponse(ExpenseReviewAuditEvent event) {
        try {
            return new ReviewAuditResponse(
                    event.getId(),
                    event.getActorSubject(),
                    event.getAction(),
                    event.getReason(),
                    event.getPreviousResultJson() == null
                            ? null
                            : objectMapper.readTree(event.getPreviousResultJson()),
                    event.getNewResultJson() == null
                            ? null
                            : objectMapper.readTree(event.getNewResultJson()),
                    event.getCreatedAt());
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Could not read review history data", exception);
        }
    }
}
