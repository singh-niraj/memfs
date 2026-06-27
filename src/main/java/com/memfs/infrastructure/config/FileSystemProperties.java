package com.memfs.infrastructure.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Strongly-typed binding of {@code memfs.config.*} from {@code application.yml}.
 */
@Component
@ConfigurationProperties(prefix = "memfs.config")
@Data
public class FileSystemProperties {

    /** Maximum allowed file size in bytes (default 100 MB). */
    private long maxFileSizeBytes = 100 * 1024 * 1024L;

    /** Maximum version history entries per file. */
    private int maxVersionsPerFile = 10;

    /** Maximum number of named snapshots. */
    private int maxSnapshots = 50;

    /** Default per-user storage quota in bytes (default 1 GB). */
    private long defaultQuotaBytes = 1024 * 1024 * 1024L;

    /** Default file lock TTL in seconds. */
    private long lockDefaultTtlSeconds = 300;

    /** Maximum absolute path length. */
    private int maxPathLength = 4096;

    /** Maximum file/directory name length. */
    private int maxNameLength = 255;

    /** Days to retain soft-deleted files in trash. */
    private int trashRetentionDays = 30;

    /** Maximum undo/redo stack depth per session. */
    private int undoStackDepth = 50;
}
