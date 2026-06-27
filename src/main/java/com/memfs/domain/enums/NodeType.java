package com.memfs.domain.enums;

/**
 * Discriminates between the types of nodes that can exist in the filesystem.
 * Aligns with the {@code node_type} PostgreSQL enum.
 */
public enum NodeType {
    FILE,
    DIRECTORY,
    SYMBOLIC_LINK,
    HARD_LINK
}
