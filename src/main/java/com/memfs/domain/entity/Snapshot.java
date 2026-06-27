package com.memfs.domain.entity;

import io.hypersistence.utils.hibernate.type.json.JsonBinaryType;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.Type;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Represents a named, point-in-time snapshot of the entire filesystem.
 *
 * <p>The full tree is serialised as {@code JSONB} in {@link #snapshotData}, enabling
 * fast partial queries via PostgreSQL's GIN index and {@code @>} operator.
 * Each entry in the map represents one node keyed by its absolute path.
 */
@Entity
@Table(name = "snapshots")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(of = "id")
@ToString(of = {"id", "name", "nodeCount", "createdAt"})
public class Snapshot {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, unique = true, length = 255)
    private String name;

    @Column
    private String description;

    @Column(name = "node_count", nullable = false)
    private int nodeCount;

    @Column(name = "total_size_bytes", nullable = false)
    private long totalSizeBytes;

    /**
     * Full serialised tree. Schema: Map keyed by absolutePath → SnapshotNodeDto.
     * Stored as JSONB for efficient partial queries and GIN indexing.
     */
    @Type(JsonBinaryType.class)
    @Column(name = "snapshot_data", columnDefinition = "jsonb", nullable = false)
    private Map<String, Object> snapshotData;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "created_by", nullable = false, length = 255)
    private String createdBy;

    @PrePersist
    void onPersist() {
        if (createdAt == null) createdAt = Instant.now();
    }
}
