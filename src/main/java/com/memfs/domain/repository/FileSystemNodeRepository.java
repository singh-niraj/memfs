package com.memfs.domain.repository;

import com.memfs.domain.entity.FileSystemNode;
import com.memfs.domain.enums.NodeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Primary repository for {@link FileSystemNode} entities.
 *
 * <p>All queries exclude soft-deleted nodes by default unless explicitly stated.
 * Path-based lookups use the unique {@code absolute_path} index for O(1) access.
 */
@Repository
public interface FileSystemNodeRepository extends JpaRepository<FileSystemNode, UUID> {

    /** Find a live (non-deleted) node by its absolute path. */
    Optional<FileSystemNode> findByAbsolutePathAndDeletedFalse(String absolutePath);

    /** Find a soft-deleted node by its original absolute path. */
    Optional<FileSystemNode> findByAbsolutePathAndDeletedTrue(String absolutePath);

    /** Check existence of a live node at the given path. */
    boolean existsByAbsolutePathAndDeletedFalse(String absolutePath);

    /** List all live immediate children of a parent node. */
    List<FileSystemNode> findByParentAndDeletedFalse(FileSystemNode parent);

    /** List all live immediate children, sorted by name. */
    List<FileSystemNode> findByParentAndDeletedFalseOrderByName(FileSystemNode parent);

    /**
     * Recursively find all live nodes whose absolute path starts with a given prefix.
     * Uses the btree index on {@code absolute_path} for efficient prefix scan.
     */
    @Query("""
        SELECT n FROM FileSystemNode n
        WHERE n.absolutePath LIKE :prefix%
          AND n.deleted = false
        ORDER BY n.absolutePath
        """)
    List<FileSystemNode> findAllDescendants(@Param("prefix") String prefix);

    /**
     * Find live files matching a name pattern (ILIKE — case-insensitive).
     */
    @Query("""
        SELECT n FROM FileSystemNode n
        WHERE n.name ILIKE :pattern
          AND n.deleted = false
          AND n.nodeType = 'FILE'
        """)
    List<FileSystemNode> findByNamePattern(@Param("pattern") String pattern);

    /** Find all live nodes of a given type. */
    List<FileSystemNode> findByNodeTypeAndDeletedFalse(NodeType nodeType);

    /** Find all live files with a specific extension (case-insensitive). */
    @Query("""
        SELECT n FROM FileSystemNode n
        WHERE LOWER(n.name) LIKE LOWER(CONCAT('%.', :extension))
          AND n.deleted = false
          AND n.nodeType = 'FILE'
        """)
    List<FileSystemNode> findByExtension(@Param("extension") String extension);

    /** Find live files within a size range (inclusive). */
    @Query("""
        SELECT n FROM FileSystemNode n
        WHERE n.sizeBytes BETWEEN :minBytes AND :maxBytes
          AND n.deleted = false
          AND n.nodeType = 'FILE'
        """)
    List<FileSystemNode> findBySizeRange(@Param("minBytes") long minBytes,
                                         @Param("maxBytes") long maxBytes);

    /** Find all live nodes owned by a specific user. */
    List<FileSystemNode> findByOwnerAndDeletedFalse(String owner);

    /** Bulk update path for a move/rename. Updates the node and all descendants. */
    @Modifying
    @Query("""
        UPDATE FileSystemNode n
        SET n.absolutePath = CONCAT(:newPrefix, SUBSTRING(n.absolutePath, LENGTH(:oldPrefix) + 1))
        WHERE n.absolutePath LIKE :oldPrefix%
          AND n.deleted = false
        """)
    int updatePathPrefix(@Param("oldPrefix") String oldPrefix,
                         @Param("newPrefix") String newPrefix);

    /** Count total live nodes under a path prefix (for recursive metrics). */
    @Query("""
        SELECT COUNT(n) FROM FileSystemNode n
        WHERE n.absolutePath LIKE :prefix%
          AND n.deleted = false
        """)
    long countDescendants(@Param("prefix") String prefix);

    /** Sum bytes of all live files under a path prefix (for quota accounting). */
    @Query("""
        SELECT COALESCE(SUM(n.sizeBytes), 0) FROM FileSystemNode n
        WHERE n.absolutePath LIKE :prefix%
          AND n.deleted = false
          AND n.nodeType = 'FILE'
        """)
    long sumSizeBytesUnder(@Param("prefix") String prefix);

    /** Find all nodes owned by a user (for quota calculation). */
    @Query("""
        SELECT COALESCE(SUM(n.sizeBytes), 0) FROM FileSystemNode n
        WHERE n.owner = :owner
          AND n.deleted = false
          AND n.nodeType = 'FILE'
        """)
    long sumSizeBytesByOwner(@Param("owner") String owner);
}
