package com.memfs.domain.repository;

import com.memfs.domain.entity.QuotaUsage;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/** Repository for per-user quota tracking with atomic update support. */
@Repository
public interface QuotaUsageRepository extends JpaRepository<QuotaUsage, String> {

    /** Pessimistic write lock for atomic quota check-and-update. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT q FROM QuotaUsage q WHERE q.identityId = :identityId")
    Optional<QuotaUsage> findByIdentityIdForUpdate(@Param("identityId") String identityId);

    Optional<QuotaUsage> findByIdentityId(String identityId);

    @Modifying
    @Query("UPDATE QuotaUsage q SET q.usedBytes = q.usedBytes + :delta WHERE q.identityId = :id")
    int incrementUsage(@Param("id") String identityId, @Param("delta") long delta);
}
