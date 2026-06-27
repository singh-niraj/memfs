package com.memfs.domain.repository;

import com.memfs.domain.entity.FileVersion;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Repository for per-file version history. */
@Repository
public interface FileVersionRepository extends JpaRepository<FileVersion, UUID> {

    List<FileVersion> findByNodeIdOrderByVersionNumberDesc(UUID nodeId);

    Optional<FileVersion> findByNodeIdAndVersionNumber(UUID nodeId, int versionNumber);

    long countByNodeId(UUID nodeId);

    /** Delete the oldest version when the version cap is exceeded. */
    @Modifying
    @Query("""
        DELETE FROM FileVersion fv
        WHERE fv.node.id = :nodeId
          AND fv.versionNumber = (
              SELECT MIN(v.versionNumber) FROM FileVersion v WHERE v.node.id = :nodeId
          )
        """)
    int deleteOldestVersion(@Param("nodeId") UUID nodeId);

    @Query("SELECT MAX(fv.versionNumber) FROM FileVersion fv WHERE fv.node.id = :nodeId")
    Optional<Integer> findMaxVersionNumber(@Param("nodeId") UUID nodeId);
}
