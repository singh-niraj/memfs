package com.memfs.application.service;

import com.memfs.api.dto.response.LockResponse;
import com.memfs.domain.entity.FileLock;
import com.memfs.domain.repository.FileLockRepository;
import com.memfs.infrastructure.config.FileSystemProperties;
import com.memfs.infrastructure.exception.Exceptions;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * Manages exclusive file locks persisted in PostgreSQL and mirrored to Redis for
 * fast distributed lookups.
 *
 * <p>Lock acquisition uses {@code SELECT FOR UPDATE} on the {@code file_locks} row
 * to prevent concurrent acquisition of the same path.
 *
 * <p>A scheduled sweeper runs every 60 seconds to evict expired locks from both
 * PostgreSQL and Redis.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class LockService {

    private static final String REDIS_LOCK_PREFIX = "memfs:lock:";

    private final FileLockRepository lockRepository;
    private final RedisTemplate<String, String> redis;
    private final FileSystemProperties props;

    /**
     * Acquires an exclusive lock on the file at {@code path} for the current user.
     *
     * @param path     absolute path of the file to lock
     * @param owner    identity acquiring the lock
     * @param ttlSecs  lock lifetime in seconds; if null uses system default
     * @return lock response with a UUID token the caller must present to unlock
     * @throws Exceptions.FileLockedException if already locked by another identity
     */
    @Transactional
    public LockResponse lock(String path, String owner, Long ttlSecs) {
        long ttl = (ttlSecs != null) ? ttlSecs : props.getLockDefaultTtlSeconds();
        Instant expiresAt = Instant.now().plusSeconds(ttl);

        Optional<FileLock> existing = lockRepository.findByNodePathForUpdate(path);

        if (existing.isPresent()) {
            FileLock lock = existing.get();
            if (!lock.isExpired()) {
                if (lock.getLockOwner().equals(owner)) {
                    // Idempotent re-lock — extend TTL
                    lock.setExpiresAt(expiresAt);
                    lockRepository.save(lock);
                    refreshRedis(path, lock.getId().toString(), ttl);
                    return toResponse(lock);
                }
                throw new Exceptions.FileLockedException(path, lock.getLockOwner());
            }
            // Expired lock — remove and re-acquire
            lockRepository.delete(lock);
            redis.delete(REDIS_LOCK_PREFIX + path);
        }

        FileLock newLock = FileLock.builder()
                .nodePath(path)
                .lockOwner(owner)
                .expiresAt(expiresAt)
                .build();

        newLock = lockRepository.save(newLock);
        refreshRedis(path, newLock.getId().toString(), ttl);

        log.info("Lock acquired: path={} owner={} expiresAt={}", path, owner, expiresAt);
        return toResponse(newLock);
    }

    /**
     * Releases a lock. Only the owner of the lock may unlock it.
     *
     * @param path    absolute path of the locked file
     * @param lockId  UUID token returned by {@link #lock}
     * @param caller  identity attempting to unlock
     * @throws Exceptions.FileLockExpiredException if the token has expired
     * @throws Exceptions.PermissionDeniedException if caller is not the lock owner
     */
    @Transactional
    public void unlock(String path, UUID lockId, String caller) {
        FileLock lock = lockRepository.findByNodePathForUpdate(path)
                .orElseThrow(() -> new Exceptions.FileLockExpiredException(path));

        if (!lock.getId().equals(lockId)) {
            throw new Exceptions.FileLockExpiredException(path);
        }
        if (!lock.getLockOwner().equals(caller)) {
            throw new Exceptions.PermissionDeniedException(path,
                    "caller '" + caller + "' is not the lock owner '" + lock.getLockOwner() + "'");
        }

        lockRepository.delete(lock);
        redis.delete(REDIS_LOCK_PREFIX + path);
        log.info("Lock released: path={} owner={}", path, caller);
    }

    /**
     * Asserts that the file at {@code path} is not locked by a different identity.
     *
     * @throws Exceptions.FileLockedException if locked by someone else
     */
    @Transactional(readOnly = true)
    public void assertNotLockedByOther(String path, String caller) {
        lockRepository.findByNodePath(path).ifPresent(lock -> {
            if (!lock.isExpired() && !lock.getLockOwner().equals(caller)) {
                throw new Exceptions.FileLockedException(path, lock.getLockOwner());
            }
        });
    }

    /** Returns whether the path currently has an active (non-expired) lock. */
    @Transactional(readOnly = true)
    public boolean isLocked(String path) {
        // Check Redis first for speed
        String redisVal = redis.opsForValue().get(REDIS_LOCK_PREFIX + path);
        if (redisVal != null) return true;
        return lockRepository.findByNodePath(path)
                .map(l -> !l.isExpired())
                .orElse(false);
    }

    /** Background sweeper — evicts expired locks every 60 seconds. */
    @Scheduled(fixedDelay = 60_000)
    @Transactional
    public void evictExpiredLocks() {
        int deleted = lockRepository.deleteExpiredLocks(Instant.now());
        if (deleted > 0) {
            log.info("Evicted {} expired file lock(s)", deleted);
        }
    }

    private void refreshRedis(String path, String lockId, long ttlSecs) {
        redis.opsForValue().set(REDIS_LOCK_PREFIX + path, lockId, ttlSecs, TimeUnit.SECONDS);
    }

    private LockResponse toResponse(FileLock lock) {
        return new LockResponse(lock.getId(), lock.getNodePath(),
                lock.getLockOwner(), lock.getAcquiredAt(), lock.getExpiresAt());
    }
}
