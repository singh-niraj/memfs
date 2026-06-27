package com.memfs.domain.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

/**
 * Tracks the storage quota usage for a single user identity.
 * {@code used_bytes} is updated atomically via optimistic locking and
 * {@code SELECT ... FOR UPDATE} to prevent over-commitment under concurrent writes.
 */
@Entity
@Table(name = "quota_usage")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(of = "identityId")
@ToString(of = {"identityId", "usedBytes", "limitBytes"})
public class QuotaUsage {

    @Id
    @Column(name = "identity_id", length = 255)
    private String identityId;

    @Column(name = "used_bytes", nullable = false)
    private long usedBytes;

    @Column(name = "limit_bytes", nullable = false)
    private long limitBytes;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(name = "version")
    private Long version;

    @PrePersist
    @PreUpdate
    void onSave() {
        updatedAt = Instant.now();
    }

    /** Available bytes remaining under quota. */
    public long availableBytes() {
        return Math.max(0, limitBytes - usedBytes);
    }

    /** Usage percentage as a value between 0.0 and 100.0. */
    public double percentUsed() {
        if (limitBytes == 0) return 100.0;
        return (usedBytes * 100.0) / limitBytes;
    }
}
