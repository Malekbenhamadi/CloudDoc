package com.clouddoc.document.repositories;

import com.clouddoc.document.entities.DocumentMetadata;
import com.clouddoc.document.entities.DocumentStatus;
import com.clouddoc.document.entities.DocumentType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DocumentMetadataRepository extends JpaRepository<DocumentMetadata, UUID> {

    List<DocumentMetadata> findAllByCompanyIdOrderByCreatedAtDesc(UUID companyId);

    @Query("""
            select document from DocumentMetadata document
            where document.companyId = :companyId
              and (:fromInclusive is null or document.createdAt >= :fromInclusive)
              and (:toExclusive is null or document.createdAt < :toExclusive)
              and (:status is null or document.status = :status)
              and (:documentType is null or document.documentType = :documentType)
            order by document.createdAt desc
            """)
    List<DocumentMetadata> searchByCompany(
            @Param("companyId") UUID companyId,
            @Param("fromInclusive") Instant fromInclusive,
            @Param("toExclusive") Instant toExclusive,
            @Param("status") DocumentStatus status,
            @Param("documentType") DocumentType documentType);

    Optional<DocumentMetadata> findByIdAndCompanyId(UUID id, UUID companyId);
}
