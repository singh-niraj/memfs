package com.memfs.domain.repository;

import com.memfs.domain.entity.AuditLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.UUID;

/** Append-only repository for audit log entries. */
@Repository
public interface AuditLogRepository extends JpaRepository<AuditLog, UUID> {

    Page<AuditLog> findByPerformedByOrderByPerformedAtDesc(String performedBy, Pageable pageable);

    Page<AuditLog> findByNodePathOrderByPerformedAtDesc(String nodePath, Pageable pageable);

    Page<AuditLog> findByPerformedAtBetweenOrderByPerformedAtDesc(
            Instant from, Instant to, Pageable pageable);
}
