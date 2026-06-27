package com.memfs.api.dto.response;

/** File content returned as Base64 to keep all responses as JSON. */
public record FileContentResponse(
    String path,
    String contentBase64,
    String checksum,
    long sizeBytes,
    String encoding
) {}
