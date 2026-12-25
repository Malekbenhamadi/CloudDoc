package com.clouddoc.processing.repositories;

import com.clouddoc.processing.entities.ProcessingJob;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface ProcessingJobRepository extends JpaRepository<ProcessingJob, UUID> {

    boolean existsByEventId(UUID eventId);

    boolean existsByDocumentId(UUID documentId);
}
