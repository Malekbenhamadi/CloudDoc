package com.clouddoc.processing.repositories;

import com.clouddoc.processing.entities.ExpenseEnrichmentOutboxEvent;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface ExpenseEnrichmentOutboxEventRepository
        extends JpaRepository<ExpenseEnrichmentOutboxEvent, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select event from ExpenseEnrichmentOutboxEvent event
            where event.publishedAt is null and event.nextAttemptAt <= :now
            order by event.createdAt, event.id
            """)
    List<ExpenseEnrichmentOutboxEvent> findPendingForUpdate(
            @Param("now") Instant now,
            Pageable pageable);
}
