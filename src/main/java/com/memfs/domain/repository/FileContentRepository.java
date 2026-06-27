package com.memfs.domain.repository;

import com.memfs.domain.entity.FileContent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

/** Repository for raw file content, intentionally decoupled from metadata. */
@Repository
public interface FileContentRepository extends JpaRepository<FileContent, UUID> {

    Optional<FileContent> findByNodeId(UUID nodeId);

    @Modifying
    @Query("UPDATE FileContent fc SET fc.content = :content WHERE fc.nodeId = :nodeId")
    int updateContent(@Param("nodeId") UUID nodeId, @Param("content") byte[] content);
}
