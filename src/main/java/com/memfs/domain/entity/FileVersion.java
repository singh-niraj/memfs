package com.memfs.domain.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.UUID;

/**
 * Immutable snapshot of a file's content at the time of a write.
 * Versions are stored in descending order; the deque is bounded by
 * {@code memfs.config.max-versions-per-file}.
 */
@Entity
@Table(
    name = "file_versions",
    uniqueConstraints = @UniqueConstraint(columnNames = {"node_id", "version_number"})
)
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(of = "id")
@ToString(of = {"id", "versionNumber", "sizeBytes"})
public class FileVersion {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "node_id", nullable = false)
    private FileSystemNode node;

    @Column(name = "version_number", nullable = false)
    private int versionNumber;

    @Column(nullable = false, columnDefinition = "BYTEA")
    private byte[] content;

    @Column(nullable = false, length = 64)
    private String checksum;

    @Column(name = "size_bytes", nullable = false)
    private long sizeBytes;

    @Column(name = "saved_at", nullable = false, updatable = false)
    private Instant savedAt;

    @Column(name = "saved_by", nullable = false, length = 255)
    private String savedBy;

    @PrePersist
    void onPersist() {
        if (savedAt == null) savedAt = Instant.now();
    }
}
