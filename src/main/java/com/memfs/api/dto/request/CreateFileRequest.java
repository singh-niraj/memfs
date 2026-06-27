package com.memfs.api.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Request body for creating a new file.
 * Content is Base64-encoded to handle binary data over JSON.
 */
public record CreateFileRequest(

    @NotBlank(message = "path must not be blank")
    @Pattern(regexp = "/.*", message = "path must be absolute")
    @Size(max = 4096, message = "path must not exceed 4096 characters")
    String path,

    /** Base64-encoded file content. May be null or empty for zero-byte files. */
    String contentBase64,

    String owner,

    String groupName,

    /** Optional initial attributes as key=value pairs. */
    java.util.Map<String, String> attributes
) {
    public CreateFileRequest {
        if (attributes == null) attributes = java.util.Map.of();
    }
}
