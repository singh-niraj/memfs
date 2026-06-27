package com.memfs.domain.entity;

import com.memfs.domain.enums.NodeType;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.JdbcType;
import org.hibernate.dialect.PostgreSQLEnumJdbcType;

import java.time.Instant;
import java.util.*;

/**
 * Core entity representing any node in the filesystem tree — file, directory, or link.
 *
 * <p>Uses the adjacency-list model: each node holds a reference to its parent.
 * The path index (absolute_path unique constraint) gives O(1) lookup without
 * traversing the tree.
 *
 * <p>Children are lazily loaded on demand via {@link #children}.
 */
@Entity
@Table(name = "file_system_nodes")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(of = "id")
@ToString(of = {"id", "absolutePath", "nodeType"})
public class FileSystemNode {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(updatable = false, nullable = false)
    private UUID id;

    @Column(nullable = false, length = 255)
    private String name;

    @Column(name = "absolute_path", nullable = false, unique = true)
    private String absolutePath;

    @Enumerated(EnumType.STRING)
    @Column(name = "node_type", nullable = false, columnDefinition = "node_type")
    @JdbcType(PostgreSQLEnumJdbcType.class)
    private NodeType nodeType;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "parent_id")
    private FileSystemNode parent;

    @OneToMany(mappedBy = "parent", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<FileSystemNode> children = new ArrayList<>();

    @Column(nullable = false, length = 255)
    private String owner;

    @Column(name = "group_name", nullable = false, length = 255)
    private String groupName;

    @Column(name = "owner_bits", nullable = false)
    private short ownerBits;

    @Column(name = "group_bits", nullable = false)
    private short groupBits;

    @Column(name = "other_bits", nullable = false)
    private short otherBits;

    @Column(name = "size_bytes", nullable = false)
    private long sizeBytes;

    @Column(length = 64)
    private String checksum;

    @Column(nullable = false)
    private boolean hidden;

    @Column(name = "is_deleted", nullable = false)
    private boolean deleted;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "modified_at", nullable = false)
    private Instant modifiedAt;

    @Column(name = "accessed_at", nullable = false)
    private Instant accessedAt;

    @OneToOne(mappedBy = "node", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private FileContent fileContent;

    @OneToMany(mappedBy = "node", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("versionNumber DESC")
    @Builder.Default
    private List<FileVersion> versions = new ArrayList<>();

    @ElementCollection
    @CollectionTable(name = "node_attributes", joinColumns = @JoinColumn(name = "node_id"))
    @MapKeyColumn(name = "attr_key")
    @Column(name = "attr_value")
    @Builder.Default
    private Map<String, String> attributes = new HashMap<>();

    @PrePersist
    void onPersist() {
        Instant now = Instant.now();
        if (createdAt == null) createdAt = now;
        if (modifiedAt == null) modifiedAt = now;
        if (accessedAt == null) accessedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        modifiedAt = Instant.now();
    }

    /** Returns the file extension, or empty string if none. */
    public String getExtension() {
        if (nodeType != NodeType.FILE) return "";
        int dot = name.lastIndexOf('.');
        return (dot >= 0 && dot < name.length() - 1) ? name.substring(dot + 1) : "";
    }

    /** {@code true} if the name starts with a dot. */
    public boolean isHiddenByName() {
        return name.startsWith(".");
    }

    /** Touch accessedAt timestamp. */
    public void touch() {
        this.accessedAt = Instant.now();
    }

    /** Soft-delete: mark as deleted and record timestamp. */
    public void softDelete() {
        this.deleted = true;
        this.deletedAt = Instant.now();
    }
}
