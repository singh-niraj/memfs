package com.memfs.api.dto.response;

import java.time.Instant;
import java.util.UUID;

/** Response for a filesystem snapshot. */
public record SnapshotResponse(
    UUID id,
    String name,
    String description,
    int nodeCount,
    long totalSizeBytes,
    Instant createdAt,
    String createdBy
) {}
