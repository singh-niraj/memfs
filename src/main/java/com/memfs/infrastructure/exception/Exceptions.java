package com.memfs.infrastructure.exception;

import org.springframework.http.HttpStatus;

/**
 * All concrete filesystem exception types, co-located for easy navigation.
 * Each inner class is a distinct, named exception with its own HTTP status.
 */
public final class Exceptions {

    private Exceptions() {}

    public static final class FileNotFoundException extends FileSystemException {
        public FileNotFoundException(String path) {
            super("File not found: " + path, path);
        }
        @Override public HttpStatus getHttpStatus() { return HttpStatus.NOT_FOUND; }
    }

    public static final class DirectoryNotFoundException extends FileSystemException {
        public DirectoryNotFoundException(String path) {
            super("Directory not found: " + path, path);
        }
        @Override public HttpStatus getHttpStatus() { return HttpStatus.NOT_FOUND; }
    }

    public static final class PathAlreadyExistsException extends FileSystemException {
        public PathAlreadyExistsException(String path) {
            super("Path already exists: " + path, path);
        }
        @Override public HttpStatus getHttpStatus() { return HttpStatus.CONFLICT; }
    }

    public static final class NotAFileException extends FileSystemException {
        public NotAFileException(String path) {
            super("Not a file: " + path, path);
        }
        @Override public HttpStatus getHttpStatus() { return HttpStatus.BAD_REQUEST; }
    }

    public static final class NotADirectoryException extends FileSystemException {
        public NotADirectoryException(String path) {
            super("Not a directory: " + path, path);
        }
        @Override public HttpStatus getHttpStatus() { return HttpStatus.BAD_REQUEST; }
    }

    public static final class DirectoryNotEmptyException extends FileSystemException {
        public DirectoryNotEmptyException(String path) {
            super("Directory is not empty: " + path, path);
        }
        @Override public HttpStatus getHttpStatus() { return HttpStatus.CONFLICT; }
    }

    public static final class PermissionDeniedException extends FileSystemException {
        public PermissionDeniedException(String path, String reason) {
            super("Permission denied on " + path + ": " + reason, path);
        }
        @Override public HttpStatus getHttpStatus() { return HttpStatus.FORBIDDEN; }
    }

    public static final class FileLockedException extends FileSystemException {
        private final String lockOwner;
        public FileLockedException(String path, String lockOwner) {
            super("File is locked by '" + lockOwner + "': " + path, path);
            this.lockOwner = lockOwner;
        }
        public String getLockOwner() { return lockOwner; }
        @Override public HttpStatus getHttpStatus() { return HttpStatus.LOCKED; }
    }

    public static final class FileLockExpiredException extends FileSystemException {
        public FileLockExpiredException(String path) {
            super("File lock has expired: " + path, path);
        }
        @Override public HttpStatus getHttpStatus() { return HttpStatus.GONE; }
    }

    public static final class QuotaExceededException extends FileSystemException {
        private final long usedBytes;
        private final long limitBytes;
        private final long requestedBytes;
        public QuotaExceededException(String owner, long usedBytes, long limitBytes, long requestedBytes) {
            super(String.format("Quota exceeded for '%s': used=%d, limit=%d, requested=%d",
                    owner, usedBytes, limitBytes, requestedBytes), null);
            this.usedBytes = usedBytes;
            this.limitBytes = limitBytes;
            this.requestedBytes = requestedBytes;
        }
        public long getUsedBytes() { return usedBytes; }
        public long getLimitBytes() { return limitBytes; }
        public long getRequestedBytes() { return requestedBytes; }
        @Override public HttpStatus getHttpStatus() { return HttpStatus.INSUFFICIENT_STORAGE; }
    }

    public static final class InvalidPathException extends FileSystemException {
        public InvalidPathException(String path, String reason) {
            super("Invalid path '" + path + "': " + reason, path);
        }
        @Override public HttpStatus getHttpStatus() { return HttpStatus.BAD_REQUEST; }
    }

    public static final class CyclicLinkException extends FileSystemException {
        public CyclicLinkException(String path) {
            super("Cyclic symbolic link detected at: " + path, path);
        }
        @Override public HttpStatus getHttpStatus() { return HttpStatus.LOOP_DETECTED; }
    }

    public static final class SnapshotNotFoundException extends FileSystemException {
        public SnapshotNotFoundException(String name) {
            super("Snapshot not found: " + name, null);
        }
        @Override public HttpStatus getHttpStatus() { return HttpStatus.NOT_FOUND; }
    }

    public static final class SnapshotLimitExceededException extends FileSystemException {
        public SnapshotLimitExceededException(int limit) {
            super("Snapshot limit of " + limit + " reached. Delete an existing snapshot first.", null);
        }
        @Override public HttpStatus getHttpStatus() { return HttpStatus.INSUFFICIENT_STORAGE; }
    }

    public static final class VersionNotFoundException extends FileSystemException {
        public VersionNotFoundException(String path, int version) {
            super("Version " + version + " not found for file: " + path, path);
        }
        @Override public HttpStatus getHttpStatus() { return HttpStatus.NOT_FOUND; }
    }

    public static final class ValidationException extends FileSystemException {
        public ValidationException(String message) {
            super(message, null);
        }
        @Override public HttpStatus getHttpStatus() { return HttpStatus.UNPROCESSABLE_ENTITY; }
    }
}
