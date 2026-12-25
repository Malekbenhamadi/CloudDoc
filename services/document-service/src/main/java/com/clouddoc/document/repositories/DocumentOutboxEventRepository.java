package com.clouddoc.document.repositories;

import com.clouddoc.document.entities.DocumentOutboxEvent;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface DocumentOutboxEventRepository extends JpaRepository<DocumentOutboxEvent, UUID> {

    long countByDocumentId(UUID documentId);

    void deleteAllByDocumentId(UUID documentId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select event from DocumentOutboxEvent event
            where event.publishedAt is null and event.nextAttemptAt <= :now
            order by event.createdAt
            """)
    List<DocumentOutboxEvent> findPendingForUpdate(@Param("now") Instant now, Pageable pageable);
}
