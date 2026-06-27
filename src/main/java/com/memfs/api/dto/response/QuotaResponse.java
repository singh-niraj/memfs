package com.memfs.api.dto.response;

/** Storage quota report for a user identity. */
public record QuotaResponse(
    String identityId,
    long usedBytes,
    long limitBytes,
    long availableBytes,
    double percentUsed
) {}
