package com.memfs.domain.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

/**
 * Stores the binary content of a regular file, separated from the metadata node
 * so that metadata-only queries (list, stat, search) never load content bytes.
 */
@Entity
@Table(name = "file_contents")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(of = "node")
public class FileContent {

    @Id
    @Column(name = "node_id")
    private java.util.UUID nodeId;

    @OneToOne(fetch = FetchType.LAZY)
    @MapsId
    @JoinColumn(name = "node_id")
    private FileSystemNode node;

    @Column(nullable = false, columnDefinition = "BYTEA")
    @Builder.Default
    private byte[] content = new byte[0];

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    @PreUpdate
    void onSave() {
        updatedAt = Instant.now();
    }
}
