package com.memfs.domain.repository;

import com.memfs.domain.entity.FileLock;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Repository for file locks with SELECT FOR UPDATE support. */
@Repository
public interface FileLockRepository extends JpaRepository<FileLock, UUID> {

    /** Pessimistic write lock — prevents concurrent lock acquisition on the same path. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT fl FROM FileLock fl WHERE fl.nodePath = :path")
    Optional<FileLock> findByNodePathForUpdate(@Param("path") String path);

    Optional<FileLock> findByNodePath(String nodePath);

    boolean existsByNodePath(String nodePath);

    /** Evict all locks that have passed their expiry time. */
    @Modifying
    @Query("DELETE FROM FileLock fl WHERE fl.expiresAt < :now")
    int deleteExpiredLocks(@Param("now") Instant now);

    List<FileLock> findAllByExpiresAtBefore(Instant threshold);
}
