package com.clouddoc.enrichment.repositories;

import com.clouddoc.enrichment.entities.ExpenseEnrichment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface ExpenseEnrichmentRepository extends JpaRepository<ExpenseEnrichment, UUID> {

    boolean existsByResultId(UUID resultId);

    Optional<ExpenseEnrichment> findByDocumentIdAndCompanyId(UUID documentId, UUID companyId);
}
