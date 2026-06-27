package com.memfs.api.dto.request;

import jakarta.validation.constraints.NotNull;

/** Request body for writing (overwriting) a file's content. */
public record WriteFileRequest(
    @NotNull(message = "contentBase64 must not be null")
    String contentBase64
) {}
