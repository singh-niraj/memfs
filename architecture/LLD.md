# Low-Level Design — In-Memory File Storage System

## 1. Package Responsibility Map

| Package | Responsibility |
|---------|---------------|
| `com.memfs.api` | Public facade — single entry point for clients |
| `com.memfs.application.command` | Immutable command objects (write intents) |
| `com.memfs.application.query` | Immutable query objects (read intents) |
| `com.memfs.application.handler` | Command/Query handlers — orchestrate services |
| `com.memfs.core.model` | Core entity types and value objects |
| `com.memfs.core.service` | Business logic — file, directory, link operations |
| `com.memfs.core.repository` | Repository interfaces (ports) |
| `com.memfs.core.validation` | Validators — name, path, content, quota |
| `com.memfs.core.snapshot` | Snapshot creation, restore, listing |
| `com.memfs.core.versioning` | Per-file version history |
| `com.memfs.core.lock` | File lock manager — acquire, release, expiry |
| `com.memfs.domain.file` | `RegularFileNode`, `FileContent`, `FileVersion` |
| `com.memfs.domain.directory` | `DirectoryNode`, tree traversal |
| `com.memfs.domain.link` | `SymbolicLink`, `HardLink` |
| `com.memfs.domain.metadata` | `FileMetadata` (immutable record) |
| `com.memfs.domain.permission` | `Permission`, `Identity`, `PermissionChecker` |
| `com.memfs.domain.quota` | `QuotaPolicy`, `QuotaTracker` |
| `com.memfs.infrastructure.storage` | `InMemoryNodeRepository`, `TrashRepository`, `SnapshotStore` |
| `com.memfs.infrastructure.metrics` | `MetricsRegistry`, `OperationTimer` |
| `com.memfs.infrastructure.logging` | `FsLogger` (structured `System.Logger` wrapper) |
| `com.memfs.io.reader` | `FileReader` — byte/string/stream read |
| `com.memfs.io.writer` | `FileWriter` — write, append, overwrite |
| `com.memfs.search` | `SearchEngine`, `FileSpecification`, composable predicates |
| `com.memfs.event` | `FileSystemEvent`, `EventBus`, `FileSystemListener` |
| `com.memfs.common.exception` | Custom exception hierarchy |
| `com.memfs.common.util` | `PathUtils`, `ChecksumCalculator`, `ClockProvider` |
| `com.memfs.common.config` | `FileSystemConfig` (immutable builder record) |

---

## 2. Core Interfaces

```
FileSystemNode (sealed interface)
  permit: DirectoryNode, RegularFileNode, SymbolicLink, HardLink

NodeRepository
  findByPath(path) → Optional<FileSystemNode>
  save(path, node)
  delete(path)
  exists(path) → boolean
  allPaths() → Stream<String>

FileOperations (core service port)
  createFile(cmd) → FileDto
  readFile(path, identity) → byte[]
  writeFile(cmd) → FileDto
  appendFile(cmd) → FileDto
  deleteFile(cmd) → void
  moveFile(cmd) → FileDto
  copyFile(cmd) → FileDto
  renameFile(cmd) → FileDto

DirectoryOperations
  createDirectory(cmd) → DirectoryDto
  deleteDirectory(cmd) → void
  listDirectory(path, identity) → List<NodeDto>
  listRecursive(path, identity) → List<NodeDto>
  printTree(path, identity) → String
  moveDirectory(cmd) → DirectoryDto

SnapshotOperations
  createSnapshot(name) → SnapshotDto
  restoreSnapshot(name) → void
  listSnapshots() → List<SnapshotDto>
  deleteSnapshot(name) → void

LockOperations
  lockFile(path, identity, ttl) → FileLockToken
  unlockFile(token, identity) → void
  isLocked(path) → boolean

SearchOperations
  search(specification, rootPath) → List<NodeDto>
  findByName(pattern, rootPath) → List<NodeDto>
  findByExtension(ext, rootPath) → List<NodeDto>

QuotaOperations
  checkQuota(identity, bytes) → void    // throws QuotaExceededException
  reportUsage(identity) → QuotaReport
  setQuota(identity, limitBytes) → void

FileValidator
  validate(name, content) → ValidationResult

CompressionStrategy
  compress(byte[]) → byte[]
  decompress(byte[]) → byte[]

EncryptionStrategy
  encrypt(byte[], key) → byte[]
  decrypt(byte[], key) → byte[]
```

---

## 3. Domain Model Detail

### 3.1 FileSystemNode (sealed)
```java
sealed interface FileSystemNode permits DirectoryNode, RegularFileNode, SymbolicLink, HardLink {
    String getName();
    FileMetadata getMetadata();
    NodeType getType();
    String getAbsolutePath();
}
```

### 3.2 FileMetadata (immutable record)
```java
record FileMetadata(
    String owner,
    String group,
    Permission permission,
    Instant createdAt,
    Instant modifiedAt,
    Instant accessedAt,
    long sizeBytes,
    boolean hidden,
    String checksum,
    Map<String, String> attributes   // copied-immutable
) {}
```

### 3.3 RegularFileNode
- `name: String` — final
- `absolutePath: String` — final
- `content: AtomicReference<byte[]>` — lock-free atomic write
- `metadata: AtomicReference<FileMetadata>` — immutable record swap
- `versions: ArrayDeque<FileVersion>` — guarded by `versionLock`
- `deleted: AtomicBoolean` — soft-delete flag
- `hardLinkCount: AtomicInteger` — reference count for hard links

### 3.4 DirectoryNode
- `name: String` — final
- `absolutePath: String` — final
- `children: ConcurrentHashMap<String, FileSystemNode>`
- `lock: ReentrantReadWriteLock` — per-directory structural lock
- `metadata: AtomicReference<FileMetadata>`

### 3.5 Permission (record)
```java
record Permission(int ownerBits, int groupBits, int otherBits) {
    // bit masks: READ=4, WRITE=2, EXECUTE=1
    boolean canRead(IdentityContext ctx, String owner, String group)
    boolean canWrite(IdentityContext ctx, String owner, String group)
    static Permission of(String notation)   // "rwxr-x---"
    static Permission DEFAULT_FILE          // rw-r--r-- = 644
    static Permission DEFAULT_DIR           // rwxr-xr-x = 755
}
```

---

## 4. Concurrency Strategy — Lock Ordering

To prevent deadlock, locks are always acquired in a consistent order:

```
1. Global snapshot lock  (StampedLock — only during snapshot/restore)
2. Source directory lock (alphabetical path ordering for move)
3. Destination directory lock
4. File content lock     (AtomicReference — no explicit lock)
5. Metadata lock         (AtomicReference — no explicit lock)
6. Version history lock  (ReentrantLock per file)
```

Move between directories: sort source/destination paths lexicographically before acquiring locks — prevents A→B and B→A deadlock.

---

## 5. Exception Hierarchy

```
FileSystemException (checked base)
  ├── FileNotFoundException
  ├── DirectoryNotFoundException
  ├── PathAlreadyExistsException
  ├── NotAFileException
  ├── NotADirectoryException
  ├── PermissionDeniedException
  ├── FileLockedException
  ├── QuotaExceededException
  ├── InvalidPathException
  ├── CyclicLinkException
  ├── SnapshotNotFoundException
  ├── SnapshotLimitExceededException
  ├── VersionNotFoundException
  └── ValidationException
```

---

## 6. Complexity Analysis

| Operation | Time | Space | Notes |
|-----------|------|-------|-------|
| `createFile` | O(d) | O(1) | d = path depth |
| `readFile` | O(1) | O(n) | n = file size |
| `writeFile` | O(1) | O(n) | atomic swap |
| `appendFile` | O(n) | O(n) | new array allocation |
| `deleteFile` (soft) | O(1) | O(1) | flag + trash insert |
| `deleteFile` (hard) | O(1) | O(n) | removes content |
| `moveFile` | O(d) | O(1) | path update + index |
| `copyFile` | O(n) | O(n) | content copy |
| `listDirectory` | O(1) | O(k) | k = children count |
| `listRecursive` | O(N) | O(N) | N = total descendants |
| `search` | O(N) | O(R) | R = result count |
| `snapshot` | O(N) | O(N) | full tree clone |
| `restoreSnapshot` | O(N) | O(N) | swap + reindex |
| `lock/unlock` | O(1) | O(1) | hash map lookup |

---

## 7. Execution Flow: Write File

```
FileSystemFacade.writeFile(path, content, identity)
 └── WriteFileCommandHandler.handle(WriteFileCommand)
      ├── PathUtils.validate(path)                   → InvalidPathException
      ├── NodeRepository.findByPath(path)            → FileNotFoundException
      ├── PermissionChecker.requireWrite(node, id)   → PermissionDeniedException
      ├── LockManager.checkNotLocked(path, id)       → FileLockedException
      ├── QuotaManager.checkAndReserve(id, size)     → QuotaExceededException
      ├── FileValidator.validate(name, content)      → ValidationException
      ├── CompressionStrategy.compress(content)      (optional hook)
      ├── EncryptionStrategy.encrypt(content, key)   (optional hook)
      ├── ChecksumCalculator.sha256(content)
      ├── VersionManager.saveCurrentVersion(node)
      ├── node.content.set(newContent)               (atomic)
      ├── node.metadata.set(updatedMetadata)         (atomic)
      ├── QuotaManager.commit(id, delta)
      ├── UndoRedoManager.push(RestoreVersionCommand)
      ├── EventBus.publish(FileWrittenEvent)
      ├── MetricsRegistry.increment(WRITES)
      └── return FileDto (immutable)
```
