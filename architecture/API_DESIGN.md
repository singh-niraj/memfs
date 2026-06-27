# API Design — In-Memory File Storage System

All public APIs are on `FileSystemFacade`. Every method is thread-safe.  
All DTOs returned are **immutable records** — no mutable state leaks.

---

## File Operations

### `createFile`
```
Purpose    : Create a new regular file at the given absolute path with optional initial content.
Signature  : FileDto createFile(String path, byte[] content, IdentityContext identity) throws FileSystemException
Arguments  :
  path       — absolute path e.g. "/home/alice/notes.txt"
  content    — initial content bytes; may be empty (new byte[0])
  identity   — caller identity for permission and quota checks
Returns    : FileDto — immutable snapshot of created file (path, size, checksum, metadata)
Exceptions :
  InvalidPathException       — path is null, blank, contains "..", or exceeds max length
  PathAlreadyExistsException — a node already exists at that path
  DirectoryNotFoundException — parent directory does not exist
  PermissionDeniedException  — caller lacks WRITE on parent directory
  QuotaExceededException     — write would exceed caller's storage quota
  ValidationException        — file name or content fails validation rules
Complexity : O(d) where d = path depth (parent traversal + hash map insert)
Thread Safe: Yes — parent directory uses write lock; path index is ConcurrentHashMap
```

### `readFile`
```
Purpose    : Read the full content of a file as a byte array.
Signature  : byte[] readFile(String path, IdentityContext identity) throws FileSystemException
Arguments  :
  path       — absolute path of the file
  identity   — caller identity for read permission check
Returns    : byte[] — defensive copy of file content
Exceptions :
  FileNotFoundException   — no file at path
  PermissionDeniedException — caller lacks READ permission
  FileLockedException     — file is write-locked and caller is not the lock owner
Complexity : O(n) where n = file size (copy)
Thread Safe: Yes — AtomicReference read; no blocking unless locked
```

### `writeFile`
```
Purpose    : Overwrite the entire content of an existing file.
Signature  : FileDto writeFile(String path, byte[] content, IdentityContext identity) throws FileSystemException
Arguments  :
  path       — absolute path of the file
  content    — new content bytes
  identity   — caller identity
Returns    : FileDto — updated file snapshot
Exceptions :
  FileNotFoundException     — no file at path
  PermissionDeniedException — lacks WRITE permission
  FileLockedException       — file locked by another identity
  QuotaExceededException    — size increase exceeds quota
  ValidationException       — content fails validator chain
Complexity : O(n) copy to version history + O(1) atomic swap
Thread Safe: Yes — AtomicReference CAS; metadata record swap
```

### `appendFile`
```
Purpose    : Append bytes to the end of an existing file.
Signature  : FileDto appendFile(String path, byte[] content, IdentityContext identity) throws FileSystemException
Returns    : FileDto
Exceptions : same as writeFile + QuotaExceededException for delta
Complexity : O(n+m) where n=existing size, m=appended size (array copy)
Thread Safe: Yes — synchronised on node for append atomicity
```

### `deleteFile`
```
Purpose    : Delete a file. Soft delete moves to trash; hard delete removes permanently.
Signature  : void deleteFile(String path, boolean hardDelete, IdentityContext identity) throws FileSystemException
Arguments  :
  path       — absolute path
  hardDelete — true = permanent; false = recoverable via restoreFile
  identity   — caller identity
Returns    : void
Exceptions :
  FileNotFoundException      — file not found in live tree
  PermissionDeniedException  — lacks WRITE on parent
  FileLockedException        — locked by another
Complexity : O(1)
Thread Safe: Yes — parent write lock + ConcurrentHashMap.remove
```

### `restoreFile`
```
Purpose    : Restore a soft-deleted file from the trash back to its original path.
Signature  : FileDto restoreFile(String path, IdentityContext identity) throws FileSystemException
Exceptions :
  FileNotFoundException      — not in trash
  PathAlreadyExistsException — something already exists at original path
  QuotaExceededException     — restoring would re-exceed quota
Complexity : O(d)
Thread Safe: Yes
```

### `moveFile`
```
Purpose    : Move a file from source path to destination path.
Signature  : FileDto moveFile(String srcPath, String dstPath, IdentityContext identity) throws FileSystemException
Exceptions :
  FileNotFoundException      — source not found
  DirectoryNotFoundException — destination parent not found
  PathAlreadyExistsException — something at destination
  PermissionDeniedException  — lacks WRITE on src parent or dst parent
  FileLockedException        — source file is locked
Complexity : O(d) — pointer swap, no content copy
Thread Safe: Yes — locks acquired in lexicographic order
```

### `copyFile`
```
Purpose    : Copy a file to a new path. Source unchanged.
Signature  : FileDto copyFile(String srcPath, String dstPath, IdentityContext identity) throws FileSystemException
Exceptions : FileNotFoundException, PathAlreadyExistsException, PermissionDeniedException, QuotaExceededException
Complexity : O(n) — content copy
Thread Safe: Yes — reads source under read lock; writes destination under write lock
```

### `renameFile`
```
Purpose    : Rename a file within its current directory.
Signature  : FileDto renameFile(String path, String newName, IdentityContext identity) throws FileSystemException
Exceptions : FileNotFoundException, PathAlreadyExistsException, PermissionDeniedException, ValidationException
Complexity : O(1) — same directory, name update only
Thread Safe: Yes — parent write lock
```

---

## Directory Operations

### `createDirectory`
```
Purpose    : Create a directory. Parent must exist. Use createDirectories for nested creation.
Signature  : DirectoryDto createDirectory(String path, IdentityContext identity) throws FileSystemException
Complexity : O(d)
Thread Safe: Yes
```

### `createDirectories`
```
Purpose    : Create a directory and all missing ancestors (mkdir -p).
Signature  : DirectoryDto createDirectories(String path, IdentityContext identity) throws FileSystemException
Complexity : O(d²) worst case; O(d) if root exists
Thread Safe: Yes
```

### `deleteDirectory`
```
Purpose    : Delete an empty directory.
Signature  : void deleteDirectory(String path, IdentityContext identity) throws FileSystemException
Exceptions : DirectoryNotFoundException, PermissionDeniedException, DirectoryNotEmptyException
Complexity : O(1)
Thread Safe: Yes
```

### `deleteDirectoryRecursive`
```
Purpose    : Delete a directory and all its contents (rm -rf).
Signature  : void deleteDirectoryRecursive(String path, IdentityContext identity) throws FileSystemException
Complexity : O(N) where N = total nodes under path
Thread Safe: Yes — post-order traversal with per-node locks
```

### `listDirectory`
```
Purpose    : List immediate children of a directory.
Signature  : List<NodeDto> listDirectory(String path, IdentityContext identity) throws FileSystemException
Returns    : Immutable list of NodeDto (sorted by name)
Complexity : O(k) where k = number of children
Thread Safe: Yes — directory read lock
```

### `listDirectoryRecursive`
```
Purpose    : List all descendants recursively.
Signature  : List<NodeDto> listDirectoryRecursive(String path, IdentityContext identity) throws FileSystemException
Complexity : O(N)
Thread Safe: Yes — read-only traversal
```

### `printTree`
```
Purpose    : Render a visual directory tree (like `tree` command).
Signature  : String printTree(String path, IdentityContext identity) throws FileSystemException
Returns    : Multi-line String with indentation and branch characters
Complexity : O(N)
Thread Safe: Yes
```

### `moveDirectory`
```
Purpose    : Move a directory subtree to a new parent.
Signature  : DirectoryDto moveDirectory(String srcPath, String dstPath, IdentityContext identity) throws FileSystemException
Complexity : O(N) — updates absolutePath of all descendants
Thread Safe: Yes — global snapshot lock held read-side to block concurrent snapshots
```

---

## Snapshot Operations

### `snapshot`
```
Purpose    : Create a named point-in-time snapshot of the entire filesystem.
Signature  : SnapshotDto snapshot(String name) throws FileSystemException
Exceptions : PathAlreadyExistsException (name collision), SnapshotLimitExceededException
Complexity : O(N)
Thread Safe: Yes — global StampedLock read stamp during clone
```

### `restoreSnapshot`
```
Purpose    : Restore the filesystem to the state captured in a named snapshot.
Signature  : void restoreSnapshot(String name) throws FileSystemException
Exceptions : SnapshotNotFoundException
Complexity : O(N)
Thread Safe: Yes — global StampedLock write stamp; all other operations blocked during restore
```

### `listSnapshots`
```
Purpose    : List all available snapshots.
Signature  : List<SnapshotDto> listSnapshots()
Complexity : O(s) where s = number of snapshots
Thread Safe: Yes
```

### `deleteSnapshot`
```
Purpose    : Delete a named snapshot.
Signature  : void deleteSnapshot(String name) throws FileSystemException
Exceptions : SnapshotNotFoundException
Complexity : O(1) — removes from snapshot map; GC handles memory
Thread Safe: Yes
```

---

## Search Operations

### `search`
```
Purpose    : Search for nodes matching a composable specification.
Signature  : List<NodeDto> search(FileSpecification spec, String rootPath) throws FileSystemException
Complexity : O(N) — full scan; O(log N) with future index
Thread Safe: Yes — read-only
```

### `findByName`
```
Purpose    : Find nodes whose name matches a regex pattern.
Signature  : List<NodeDto> findByName(String pattern, String rootPath) throws FileSystemException
Complexity : O(N)
Thread Safe: Yes
```

### `findByExtension`
```
Purpose    : Find all files with a specific extension.
Signature  : List<NodeDto> findByExtension(String extension, String rootPath) throws FileSystemException
Complexity : O(N)
Thread Safe: Yes
```

---

## Lock Operations

### `lock`
```
Purpose    : Acquire an exclusive write lock on a file.
Signature  : FileLockToken lock(String path, IdentityContext identity, Duration ttl) throws FileSystemException
Returns    : FileLockToken — must be presented to unlock
Exceptions : FileNotFoundException, FileLockedException (already locked)
Complexity : O(1)
Thread Safe: Yes — ConcurrentHashMap.compute atomicity
```

### `unlock`
```
Purpose    : Release a previously acquired file lock.
Signature  : void unlock(FileLockToken token, IdentityContext identity) throws FileSystemException
Exceptions : PermissionDeniedException (not lock owner), FileLockExpiredException
Complexity : O(1)
Thread Safe: Yes
```

---

## I/O Operations

### `read`
```
Purpose    : Read file content as a string (UTF-8).
Signature  : String read(String path, IdentityContext identity) throws FileSystemException
Complexity : O(n)
Thread Safe: Yes
```

### `write`
```
Purpose    : Write string content to a file (UTF-8).
Signature  : FileDto write(String path, String content, IdentityContext identity) throws FileSystemException
Complexity : O(n)
Thread Safe: Yes
```

### `append`
```
Purpose    : Append a string to a file (UTF-8).
Signature  : FileDto append(String path, String content, IdentityContext identity) throws FileSystemException
Complexity : O(n+m)
Thread Safe: Yes
```

---

## Version History

### `listVersions`
```
Purpose    : List all stored versions of a file.
Signature  : List<FileVersionDto> listVersions(String path, IdentityContext identity) throws FileSystemException
Complexity : O(v)
Thread Safe: Yes
```

### `restoreVersion`
```
Purpose    : Restore a file to a specific version.
Signature  : FileDto restoreVersion(String path, int versionId, IdentityContext identity) throws FileSystemException
Exceptions : FileNotFoundException, VersionNotFoundException, PermissionDeniedException
Complexity : O(v + n)
Thread Safe: Yes
```

---

## Quota Operations

### `getQuotaReport`
```
Purpose    : Report current usage and limit for an identity.
Signature  : QuotaReport getQuotaReport(IdentityContext identity)
Returns    : QuotaReport(usedBytes, limitBytes, availableBytes, percentUsed)
Complexity : O(1)
Thread Safe: Yes — LongAdder read
```

### `setQuota`
```
Purpose    : Set storage quota for an identity (admin operation).
Signature  : void setQuota(String identityId, long limitBytes, IdentityContext adminIdentity)
Complexity : O(1)
Thread Safe: Yes
```
