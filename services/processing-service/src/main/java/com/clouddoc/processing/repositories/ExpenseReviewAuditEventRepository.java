package com.clouddoc.processing.repositories;

import com.clouddoc.processing.entities.ExpenseReviewAuditEvent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ExpenseReviewAuditEventRepository extends JpaRepository<ExpenseReviewAuditEvent, UUID> {

    List<ExpenseReviewAuditEvent> findAllByExtractionResultIdOrderByCreatedAtAsc(UUID extractionResultId);
}
