package com.memfs.api.dto.request;

import jakarta.validation.constraints.Min;

/** Request body for acquiring a file lock. */
public record LockRequest(
    /** Lock TTL in seconds. Defaults to the system default if not specified. */
    @Min(value = 1, message = "ttlSeconds must be at least 1")
    Long ttlSeconds
) {}
