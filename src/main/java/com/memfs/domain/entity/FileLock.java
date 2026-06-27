package com.memfs.domain.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.UUID;

/**
 * Represents an active exclusive write-lock on a filesystem node.
 *
 * <p>Persisted to PostgreSQL for durability across restarts.
 * Also mirrored to Redis with the same TTL for fast distributed lookups.
 */
@Entity
@Table(name = "file_locks")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(of = "id")
@ToString(of = {"id", "nodePath", "lockOwner", "expiresAt"})
public class FileLock {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "node_path", nullable = false, unique = true)
    private String nodePath;

    @Column(name = "lock_owner", nullable = false, length = 255)
    private String lockOwner;

    @Column(name = "acquired_at", nullable = false, updatable = false)
    private Instant acquiredAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @PrePersist
    void onPersist() {
        if (acquiredAt == null) acquiredAt = Instant.now();
    }

    /** Returns {@code true} if the lock has passed its expiry time. */
    public boolean isExpired() {
        return Instant.now().isAfter(expiresAt);
    }
}
