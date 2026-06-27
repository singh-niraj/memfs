package com.memfs.api.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/** Request body for move and copy operations. */
public record MoveRequest(
    @NotBlank
    @Pattern(regexp = "/.*", message = "destination must be an absolute path")
    String destination
) {}
