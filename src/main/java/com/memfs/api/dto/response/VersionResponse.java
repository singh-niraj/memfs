package com.memfs.api.dto.response;

import java.time.Instant;
import java.util.UUID;

/** Response for a single file version entry. */
public record VersionResponse(
    UUID id,
    int versionNumber,
    String checksum,
    long sizeBytes,
    Instant savedAt,
    String savedBy
) {}
