# Error Handling — In-Memory File Storage System

## 1. Exception Hierarchy

```
FileSystemException (checked — forces callers to handle)
  │
  ├── FileNotFoundException          — path exists nowhere in the live tree
  ├── DirectoryNotFoundException     — parent directory does not exist
  ├── PathAlreadyExistsException     — creation target already occupied
  ├── NotAFileException              — expected RegularFileNode, found DirectoryNode
  ├── NotADirectoryException         — expected DirectoryNode, found file
  ├── DirectoryNotEmptyException     — deleteDirectory on non-empty dir
  ├── PermissionDeniedException      — caller lacks required permission bits
  ├── FileLockedException            — file locked by another identity
  ├── FileLockExpiredException       — lock token is no longer valid (TTL expired)
  ├── QuotaExceededException         — write would exceed storage quota
  ├── InvalidPathException           — null, blank, traversal attack, too long
  ├── CyclicLinkException            — symbolic link resolution exceeded hop limit
  ├── SnapshotNotFoundException      — no snapshot with given name
  ├── SnapshotLimitExceededException — too many snapshots; delete one first
  ├── VersionNotFoundException       — file version ID not found in history
  └── ValidationException            — file name or content rejected by validator chain
```

All exceptions carry:
- `message` — human-readable description
- `path` — the path involved (where applicable)
- `operation` — which API method triggered it
- `cause` — wrapped underlying exception (if any)

---

## 2. Design Principles

### 2.1 Checked vs Unchecked
`FileSystemException` is **checked**. The API contract forces callers to decide how to handle each failure mode. This matches the production expectation: file I/O operations fail — callers must be aware.

Internal programming errors (null passed where non-null required) throw `NullPointerException` or `IllegalArgumentException` — unchecked, indicating a bug in calling code, not a recoverable runtime condition.

### 2.2 No Raw Exceptions Leaked
Services never propagate raw `RuntimeException` or `Exception`. Every exception is wrapped or rethrown as a typed `FileSystemException` subtype.

### 2.3 Exception Messages Include Context
```java
throw new FileNotFoundException(
    "No file found at path: " + path + " (operation: readFile, caller: " + identity.userId() + ")"
);
```

### 2.4 Early Validation
Validation happens **before** any state mutation. Services validate path, permissions, quota, and content before touching the node tree — ensuring partial-mutation failures are minimised.

---

## 3. Partial Failure & Rollback

### 3.1 createFile
1. Quota reserved
2. Directory write lock acquired
3. Node inserted into directory
4. Path index updated

If step 3 fails (e.g., `PathAlreadyExistsException` from concurrent insert):
- Rollback: quota reservation reverted (`QuotaManager.rollback`)
- Directory write lock released
- Path index untouched (never reached)

### 3.2 moveFile
1. Source directory write lock acquired (lexicographic order)
2. Destination directory write lock acquired
3. Remove from source directory
4. Add to destination directory
5. Update path index (delete old, insert new)

If step 4 fails (`PathAlreadyExistsException`):
- Rollback: re-add to source directory (step 3 is reverted)
- Both locks released
- Path index unchanged

### 3.3 writeFile
1. Quota delta reserved
2. Current content saved to version history
3. Content atomically swapped
4. Metadata atomically updated

If step 2 fails (version storage full):
- Rollback: quota delta reverted
- No content change made

### 3.4 restoreSnapshot
1. Global write lock acquired (all other operations blocked)
2. Path index cleared
3. Tree re-indexed from snapshot root

If step 3 fails midway (OOM):
- Filesystem is in an inconsistent state — this is documented as a non-recoverable error
- Recommended mitigation: validate snapshot integrity before restore

---

## 4. Validation Errors

### Path Validation (`PathUtils.validate`)
| Condition | Exception |
|-----------|-----------|
| null or blank | `InvalidPathException` |
| Does not start with `/` | `InvalidPathException` |
| Contains `..` | `InvalidPathException` (path traversal prevention) |
| Exceeds `MAX_PATH_LENGTH` (4096) | `InvalidPathException` |
| Contains null byte `\0` | `InvalidPathException` |

### Name Validation
| Condition | Exception |
|-----------|-----------|
| Empty string | `ValidationException` |
| Contains `/` | `ValidationException` |
| Exceeds 255 characters | `ValidationException` |
| Contains control characters | `ValidationException` |

### Content Validation (pluggable `FileValidator` chain)
| Rule | Exception |
|------|-----------|
| Content exceeds max file size | `ValidationException` |
| Extension not in whitelist (if configured) | `ValidationException` |
| Custom validator rejection | `ValidationException` with validator's message |

---

## 5. Permission Errors

`PermissionDeniedException` is thrown when:
- Creating a file in a directory where caller lacks WRITE
- Reading a file where caller lacks READ
- Deleting a file where caller lacks WRITE on parent directory
- Unlocking a file locked by a different identity
- Changing owner/permissions without being owner or in admin group

Error message includes: `caller`, `required permission`, `actual permission`, `path`.

---

## 6. Quota Errors

`QuotaExceededException` includes:
- `usedBytes` — current usage
- `limitBytes` — configured limit
- `requestedBytes` — what the operation needed
- `availableBytes` — how much was actually available

This allows callers to inform users exactly how much space they need to free.

---

## 7. Lock Errors

`FileLockedException` includes:
- `lockOwner` — who holds the lock
- `lockedSince` — when the lock was acquired
- `expiresAt` — when the lock will auto-expire
- `lockId` — the UUID of the active lock

`FileLockExpiredException` — thrown when a caller attempts to `unlock()` with a token whose TTL has passed and the lock has been reclaimed.

---

## 8. Logging Strategy

| Level | When |
|-------|------|
| `TRACE` | Per-method entry/exit (disabled in production) |
| `DEBUG` | Lock acquisition/release, quota reservation |
| `INFO`  | Create, delete, move, snapshot, restore — successful |
| `WARN`  | Permission denied, quota exceeded, lock conflicts |
| `ERROR` | Unexpected `RuntimeException` caught in facade |

All log lines include: `operationId` (UUID per API call), `path`, `identity`, `durationMs`.

---

## 9. Corrupted Snapshot Detection

Before restoring a snapshot, `SnapshotValidator` checks:
- All nodes have non-null names and paths
- All `DirectoryNode` paths match the path implied by parent + name
- No circular references in the tree (bounded DFS)
- `FileMetadata` checksums present for all `RegularFileNode` instances

If validation fails: `SnapshotCorruptException` (subtype of `FileSystemException`) is thrown and the live state is left intact.
