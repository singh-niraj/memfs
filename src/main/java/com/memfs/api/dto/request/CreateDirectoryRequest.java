package com.memfs.api.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/** Request body for creating a directory. */
public record CreateDirectoryRequest(
    @NotBlank
    @Pattern(regexp = "/.*", message = "path must be absolute")
    String path,

    /** If true, create all missing parent directories. */
    boolean createParents
) {}
