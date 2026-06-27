# Functional Requirements

## FR-1: File Operations

| ID | Requirement | Priority |
|----|-------------|----------|
| FR-1.1 | Create a file at an absolute path with optional initial content | P0 |
| FR-1.2 | Read file content as bytes or string | P0 |
| FR-1.3 | Write (overwrite) file content | P0 |
| FR-1.4 | Append content to an existing file | P0 |
| FR-1.5 | Delete a file (soft delete by default) | P0 |
| FR-1.6 | Hard delete a file permanently | P0 |
| FR-1.7 | Restore a soft-deleted file | P1 |
| FR-1.8 | Move a file to a different directory | P0 |
| FR-1.9 | Copy a file to a destination path | P0 |
| FR-1.10 | Rename a file in-place | P0 |
| FR-1.11 | Search files by name, extension, size, or content | P1 |
| FR-1.12 | Lock a file for exclusive write access | P1 |
| FR-1.13 | Unlock a previously locked file | P1 |

## FR-2: Directory Operations

| ID | Requirement | Priority |
|----|-------------|----------|
| FR-2.1 | Create a directory (including nested) | P0 |
| FR-2.2 | Delete an empty directory | P0 |
| FR-2.3 | Recursively delete a directory and all contents | P0 |
| FR-2.4 | Move a directory to a new parent | P1 |
| FR-2.5 | List immediate children of a directory | P0 |
| FR-2.6 | Recursively list all descendants | P0 |
| FR-2.7 | Print directory tree with indentation | P1 |
| FR-2.8 | Rename a directory | P1 |

## FR-3: Metadata

| ID | Requirement | Priority |
|----|-------------|----------|
| FR-3.1 | Track created time, modified time, accessed time | P0 |
| FR-3.2 | Track file size in bytes | P0 |
| FR-3.3 | Track owner (user identity string) | P0 |
| FR-3.4 | Track owning group | P1 |
| FR-3.5 | Track file extension | P0 |
| FR-3.6 | Report absolute and relative paths | P0 |
| FR-3.7 | Support hidden files (names starting with `.`) | P1 |
| FR-3.8 | Support arbitrary key-value file attributes | P1 |
| FR-3.9 | Compute and store checksum (SHA-256) | P1 |

## FR-4: Permissions

| ID | Requirement | Priority |
|----|-------------|----------|
| FR-4.1 | Assign read, write, execute permissions per owner/group/other | P0 |
| FR-4.2 | Enforce permissions on all file and directory operations | P0 |
| FR-4.3 | Change permissions (chmod equivalent) | P1 |
| FR-4.4 | Change owner (chown equivalent) | P1 |

## FR-5: Snapshots & Version History

| ID | Requirement | Priority |
|----|-------------|----------|
| FR-5.1 | Create a named snapshot of the entire filesystem | P1 |
| FR-5.2 | Restore filesystem to a previous snapshot | P1 |
| FR-5.3 | List all available snapshots | P1 |
| FR-5.4 | Delete a snapshot | P2 |
| FR-5.5 | Track version history per file (each write creates a version) | P1 |
| FR-5.6 | Restore a file to a specific version | P1 |

## FR-6: Undo / Redo

| ID | Requirement | Priority |
|----|-------------|----------|
| FR-6.1 | Undo the last mutating operation | P2 |
| FR-6.2 | Redo a previously undone operation | P2 |
| FR-6.3 | Support undo/redo stack depth of at least 50 operations | P2 |

## FR-7: Links

| ID | Requirement | Priority |
|----|-------------|----------|
| FR-7.1 | Create a symbolic link pointing to a target path | P2 |
| FR-7.2 | Create a hard link sharing data with a target file | P2 |
| FR-7.3 | Resolve symbolic links to their target | P2 |
| FR-7.4 | Detect and reject circular symbolic links | P2 |

## FR-8: Storage Quota

| ID | Requirement | Priority |
|----|-------------|----------|
| FR-8.1 | Enforce per-user or global storage quota in bytes | P1 |
| FR-8.2 | Report current usage and remaining quota | P1 |
| FR-8.3 | Reject writes that exceed quota | P1 |

## FR-9: Hooks (Extension Points)

| ID | Requirement | Priority |
|----|-------------|----------|
| FR-9.1 | Compression hook — pluggable compress/decompress strategy | P2 |
| FR-9.2 | Encryption hook — pluggable encrypt/decrypt strategy | P2 |
| FR-9.3 | Duplicate detection — detect content-identical files by checksum | P2 |
| FR-9.4 | File validation — pluggable pre-write content validator | P2 |
