package com.memfs.api.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Request body for creating a named filesystem snapshot. */
public record SnapshotRequest(
    @NotBlank
    @Size(max = 255, message = "snapshot name must not exceed 255 characters")
    String name,

    String description
) {}
