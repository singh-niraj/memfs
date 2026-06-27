package com.memfs.api.dto.response;

import java.time.Instant;
import java.util.UUID;

/** Response for a successfully acquired file lock. */
public record LockResponse(
    UUID lockId,
    String path,
    String owner,
    Instant acquiredAt,
    Instant expiresAt
) {}
