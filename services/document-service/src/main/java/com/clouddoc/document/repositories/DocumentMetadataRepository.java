package com.clouddoc.document.repositories;

import com.clouddoc.document.entities.DocumentMetadata;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DocumentMetadataRepository extends JpaRepository<DocumentMetadata, UUID> {

    List<DocumentMetadata> findAllByCompanyIdOrderByCreatedAtDesc(UUID companyId);

    Optional<DocumentMetadata> findByIdAndCompanyId(UUID id, UUID companyId);
}
