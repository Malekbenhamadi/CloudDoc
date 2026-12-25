package com.clouddoc.processing.repositories;

import com.clouddoc.processing.entities.ProcessingJob;
import com.clouddoc.processing.entities.ProcessingJobStatus;
import com.clouddoc.processing.entities.TextractSubmissionStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProcessingJobRepository extends JpaRepository<ProcessingJob, UUID> {

    boolean existsByEventId(UUID eventId);

    boolean existsByDocumentId(UUID documentId);

    Optional<ProcessingJob> findByTextractJobId(String textractJobId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select job from ProcessingJob job where job.textractJobId = :textractJobId")
    Optional<ProcessingJob> findForUpdateByTextractJobId(@Param("textractJobId") String textractJobId);

    Optional<ProcessingJob> findByDocumentIdAndCompanyId(UUID documentId, UUID companyId);

    List<ProcessingJob> findAllByCompanyIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtAsc(
            UUID companyId,
            Instant startInclusive,
            Instant endExclusive);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select job from ProcessingJob job where job.id = :id")
    Optional<ProcessingJob> findForUpdateById(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select job from ProcessingJob job
            where job.status = :status
                and job.textractStatus = :textractStatus
                and job.nextAttemptAt <= :now
            order by job.createdAt
            """)
    List<ProcessingJob> findDispatchableJobsForUpdate(
            @Param("status") ProcessingJobStatus status,
            @Param("textractStatus") TextractSubmissionStatus textractStatus,
            @Param("now") Instant now,
            Pageable pageable);
}
