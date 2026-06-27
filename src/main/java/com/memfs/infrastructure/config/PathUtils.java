package com.memfs.infrastructure.config;

import com.memfs.infrastructure.exception.Exceptions;

/**
 * Pure utility for path validation and manipulation.
 * All methods are static and stateless — safe to call from any thread.
 */
public final class PathUtils {

    public static final String ROOT = "/";
    private static final int MAX_PATH_LENGTH = 4096;
    private static final int MAX_NAME_LENGTH = 255;

    private PathUtils() {}

    /**
     * Validates an absolute path. Throws {@link Exceptions.InvalidPathException} on any violation.
     * Checks: non-null, non-blank, starts with /, no .., no null bytes, within length limit.
     */
    public static void validate(String path) {
        if (path == null || path.isBlank()) {
            throw new Exceptions.InvalidPathException(path, "path must not be null or blank");
        }
        if (!path.startsWith("/")) {
            throw new Exceptions.InvalidPathException(path, "path must be absolute (start with /)");
        }
        if (path.contains("..")) {
            throw new Exceptions.InvalidPathException(path, "path traversal not allowed (..)");
        }
        if (path.contains("\0")) {
            throw new Exceptions.InvalidPathException(path, "path must not contain null bytes");
        }
        if (path.length() > MAX_PATH_LENGTH) {
            throw new Exceptions.InvalidPathException(path, "path exceeds maximum length of " + MAX_PATH_LENGTH);
        }
    }

    /**
     * Validates a node name (no slashes, no control characters, within length limit).
     */
    public static void validateName(String name) {
        if (name == null || name.isBlank()) {
            throw new Exceptions.ValidationException("name must not be null or blank");
        }
        if (name.contains("/")) {
            throw new Exceptions.ValidationException("name must not contain slashes: " + name);
        }
        if (name.length() > MAX_NAME_LENGTH) {
            throw new Exceptions.ValidationException("name exceeds " + MAX_NAME_LENGTH + " characters: " + name);
        }
        if (name.chars().anyMatch(c -> c < 32 && c != 9)) {
            throw new Exceptions.ValidationException("name must not contain control characters: " + name);
        }
    }

    /** Returns the parent path of a given absolute path, or {@code /} if already at root. */
    public static String parentPath(String path) {
        if (ROOT.equals(path)) return ROOT;
        int last = path.lastIndexOf('/');
        return last == 0 ? ROOT : path.substring(0, last);
    }

    /** Returns the last component (name) of a path. */
    public static String fileName(String path) {
        if (ROOT.equals(path)) return ROOT;
        return path.substring(path.lastIndexOf('/') + 1);
    }

    /** Joins a parent path with a child name, handling root correctly. */
    public static String join(String parent, String name) {
        return ROOT.equals(parent) ? ROOT + name : parent + "/" + name;
    }

    /** Normalises double slashes and trailing slashes (except root). */
    public static String normalize(String path) {
        String result = path.replaceAll("/+", "/");
        if (result.length() > 1 && result.endsWith("/")) {
            result = result.substring(0, result.length() - 1);
        }
        return result;
    }
}
