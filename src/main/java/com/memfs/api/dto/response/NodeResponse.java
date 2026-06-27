package com.memfs.api.dto.response;

import com.memfs.domain.enums.NodeType;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Immutable response DTO for any filesystem node.
 * Never exposes internal IDs in write contexts — absolute path is the stable identifier.
 */
public record NodeResponse(
    UUID id,
    String name,
    String absolutePath,
    NodeType nodeType,
    String owner,
    String groupName,
    String permissions,       // e.g. "rwxr-xr-x"
    long sizeBytes,
    String checksum,
    boolean hidden,
    String extension,
    Instant createdAt,
    Instant modifiedAt,
    Instant accessedAt,
    Map<String, String> attributes,
    int versionCount,
    boolean locked
) {}
