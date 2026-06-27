package com.memfs.application.service;

import com.memfs.api.dto.response.NodeResponse;
import com.memfs.domain.entity.FileSystemNode;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Maps {@link FileSystemNode} entities to immutable {@link NodeResponse} DTOs.
 * Kept as a plain component rather than MapStruct because the mapping requires
 * non-entity inputs (versionCount, locked).
 */
@Component
public class NodeResponseMapper {

    /**
     * Converts a node entity plus runtime state into an immutable response record.
     *
     * @param node         the entity from the repository
     * @param versionCount number of stored versions (queried separately to avoid N+1)
     * @param locked       whether the file is currently locked
     */
    public NodeResponse toNodeResponse(FileSystemNode node, int versionCount, boolean locked) {
        String permissions = PermissionService.toNotation(
                node.getOwnerBits(), node.getGroupBits(), node.getOtherBits());

        return new NodeResponse(
                node.getId(),
                node.getName(),
                node.getAbsolutePath(),
                node.getNodeType(),
                node.getOwner(),
                node.getGroupName(),
                permissions,
                node.getSizeBytes(),
                node.getChecksum(),
                node.isHidden(),
                node.getExtension(),
                node.getCreatedAt(),
                node.getModifiedAt(),
                node.getAccessedAt(),
                Map.copyOf(node.getAttributes()),
                versionCount,
                locked
        );
    }
}
