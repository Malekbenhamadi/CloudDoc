package com.clouddoc.processing.repositories;

import com.clouddoc.processing.entities.ExpenseExtractionResult;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.List;
import java.util.UUID;

public interface ExpenseExtractionResultRepository extends JpaRepository<ExpenseExtractionResult, UUID> {

    Optional<ExpenseExtractionResult> findByDocumentIdAndCompanyId(UUID documentId, UUID companyId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select result from ExpenseExtractionResult result
            where result.documentId = :documentId and result.companyId = :companyId
            """)
    Optional<ExpenseExtractionResult> findForUpdateByDocumentIdAndCompanyId(
            @Param("documentId") UUID documentId,
            @Param("companyId") UUID companyId);

    boolean existsByProcessingJobId(UUID processingJobId);

    Optional<ExpenseExtractionResult> findByProcessingJobId(UUID processingJobId);

    List<ExpenseExtractionResult> findAllByCompanyIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtAsc(
            UUID companyId,
            java.time.Instant startInclusive,
            java.time.Instant endExclusive);

    List<ExpenseExtractionResult> findAllByCompanyIdAndDocumentIdNotOrderByCreatedAtDesc(
            UUID companyId,
            UUID documentId);
}
