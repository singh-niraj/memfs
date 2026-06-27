package com.memfs.infrastructure.exception;

import org.springframework.http.HttpStatus;

/**
 * Base exception for all filesystem operations.
 * Every subtype maps to a specific HTTP status via {@link #getHttpStatus()}.
 */
public abstract class FileSystemException extends RuntimeException {

    private final String path;

    protected FileSystemException(String message, String path) {
        super(message);
        this.path = path;
    }

    protected FileSystemException(String message, String path, Throwable cause) {
        super(message, cause);
        this.path = path;
    }

    public String getPath() { return path; }

    public abstract HttpStatus getHttpStatus();
}
