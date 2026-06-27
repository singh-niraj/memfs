package com.memfs.application.service;

import com.memfs.api.dto.response.QuotaResponse;
import com.memfs.domain.entity.QuotaUsage;
import com.memfs.domain.repository.QuotaUsageRepository;
import com.memfs.infrastructure.config.FileSystemProperties;
import com.memfs.infrastructure.exception.Exceptions;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Enforces per-user storage quota using a pessimistic-write lock on the {@code quota_usage} row.
 *
 * <p>The two-phase protocol (reserve → commit/rollback) ensures quota is never
 * over-committed under concurrent writes:
 * <ol>
 *   <li>Acquire {@code SELECT FOR UPDATE} on the quota row</li>
 *   <li>Check {@code used + delta <= limit}</li>
 *   <li>Update {@code used_bytes} and release the lock within the transaction</li>
 * </ol>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class QuotaService {

    private final QuotaUsageRepository quotaRepository;
    private final FileSystemProperties props;

    /**
     * Atomically checks and reserves {@code deltaBytes} of quota for the given user.
     * The reservation is committed by leaving the transaction. Rollback reverts the row.
     *
     * @throws Exceptions.QuotaExceededException if the write would exceed the limit
     */
    @Transactional
    public void reserveAndCommit(String identityId, long deltaBytes) {
        if (deltaBytes <= 0) return;

        QuotaUsage quota = quotaRepository.findByIdentityIdForUpdate(identityId)
                .orElseGet(() -> createDefaultQuota(identityId));

        long newUsed = quota.getUsedBytes() + deltaBytes;
        if (newUsed > quota.getLimitBytes()) {
            throw new Exceptions.QuotaExceededException(
                    identityId, quota.getUsedBytes(), quota.getLimitBytes(), deltaBytes);
        }

        quota.setUsedBytes(newUsed);
        quotaRepository.save(quota);
        log.debug("Quota reserved: user={} delta={} newUsed={}", identityId, deltaBytes, newUsed);
    }

    /**
     * Releases (decrements) quota when a file is deleted.
     */
    @Transactional
    public void release(String identityId, long deltaBytes) {
        if (deltaBytes <= 0) return;

        quotaRepository.findByIdentityIdForUpdate(identityId).ifPresent(quota -> {
            quota.setUsedBytes(Math.max(0, quota.getUsedBytes() - deltaBytes));
            quotaRepository.save(quota);
        });
    }

    /**
     * Sets the quota limit for an identity.
     */
    @Transactional
    public void setLimit(String identityId, long limitBytes) {
        QuotaUsage quota = quotaRepository.findByIdentityIdForUpdate(identityId)
                .orElseGet(() -> createDefaultQuota(identityId));
        quota.setLimitBytes(limitBytes);
        quotaRepository.save(quota);
    }

    /**
     * Returns a snapshot of the current quota usage for an identity.
     */
    @Transactional(readOnly = true)
    public QuotaResponse getReport(String identityId) {
        QuotaUsage quota = quotaRepository.findByIdentityId(identityId)
                .orElseGet(() -> createDefaultQuota(identityId));
        return new QuotaResponse(
                identityId,
                quota.getUsedBytes(),
                quota.getLimitBytes(),
                quota.availableBytes(),
                quota.percentUsed()
        );
    }

    private QuotaUsage createDefaultQuota(String identityId) {
        QuotaUsage q = QuotaUsage.builder()
                .identityId(identityId)
                .usedBytes(0)
                .limitBytes(props.getDefaultQuotaBytes())
                .build();
        return quotaRepository.save(q);
    }
}
