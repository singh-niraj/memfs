# High-Level Design — In-Memory File Storage System

## 1. Problem Statement

Design a thread-safe, in-memory file storage system that supports the full lifecycle of files and directories — creation, reading, writing, moving, copying, deletion, recovery, snapshots, version history, and extensible hooks for compression and encryption — with production-grade observability, permission enforcement, and quota management.

---

## 2. Architecture Overview

```
┌─────────────────────────────────────────────────────────────────────┐
│                        Client / Test / API Layer                    │
│              FileSystemFacade  (single entry point)                 │
└───────────────────────────┬─────────────────────────────────────────┘
                            │  Commands & Queries (CQRS-lite)
┌───────────────────────────▼─────────────────────────────────────────┐
│                     Application Layer                               │
│   CommandHandlers (write)          QueryHandlers (read-only)        │
│   UndoRedoManager                  SearchEngine                     │
└──────┬─────────────────────────────────────────┬────────────────────┘
       │ Core Services                           │ Domain Objects
┌──────▼──────────────────┐   ┌──────────────────▼──────────────────┐
│    Core Service Layer   │   │          Domain Layer               │
│  FileService            │   │  FileNode (sealed)                  │
│  DirectoryService       │   │  DirectoryNode                      │
│  SnapshotService        │   │  FileMetadata (record, immutable)   │
│  LockManager            │   │  Permission (record)                │
│  QuotaManager           │   │  SymbolicLink / HardLink            │
│  VersionManager         │   │  FileContent (AtomicReference)      │
└──────┬──────────────────┘   └─────────────────────────────────────┘
       │
┌──────▼──────────────────────────────────────────────────────────────┐
│                   Infrastructure / Storage Layer                    │
│  InMemoryNodeRepository   (ConcurrentHashMap path → node)          │
│  TrashRepository          (soft-deleted nodes)                      │
│  SnapshotStore            (named snapshots)                         │
│  MetricsRegistry          (LongAdder counters)                      │
│  StructuredLogger         (System.Logger wrapper)                   │
└─────────────────────────────────────────────────────────────────────┘
```

---

## 3. Subsystems

### 3.1 Node Hierarchy (Composite Pattern)
```
FileSystemNode (sealed interface)
  ├── DirectoryNode   — children: ConcurrentHashMap<String, FileSystemNode>
  ├── RegularFileNode — content: AtomicReference<byte[]>
  ├── SymbolicLink    — target path: String
  └── HardLink        — shared FileContent reference
```

### 3.2 Storage Layer
- **Primary index**: `ConcurrentHashMap<String, FileSystemNode>` keyed by absolute path.
- **Trash**: `ConcurrentHashMap<String, TrashedEntry>` — retains original path and deletion time.
- **Snapshot store**: `ConcurrentHashMap<String, SnapshotEntry>` — deep-cloned forest.
- Root directory `/` is the single point of tree traversal.

### 3.3 Concurrency Model
| Resource | Mechanism | Rationale |
|----------|-----------|-----------|
| Directory children | `ReentrantReadWriteLock` per directory | High read concurrency |
| File content | `AtomicReference<byte[]>` | Lock-free atomic swap on write |
| File metadata | `AtomicReference<FileMetadata>` (immutable record) | Lock-free timestamp update |
| Path index | `ConcurrentHashMap` | Built-in segment locking |
| File locks | `ConcurrentHashMap<path, FileLock>` + `ReentrantLock` | Explicit user-facing locks |
| Quota counters | `LongAdder` | High-write-throughput counter |
| Undo/Redo stacks | `ArrayDeque` guarded by `ReentrantLock` per session | Session-local |

### 3.4 Permission Model
Unix-style 9-bit permission (rwxrwxrwx) stored as a `Permission` record.  
Enforced at the **service layer** before any mutation or read.  
`PermissionChecker` is a pure function: `(identity, permission, requiredBits) → boolean`.

### 3.5 Snapshot Strategy
1. Acquire global read lock on the root node (prevents mutations during snapshot).
2. Deep-clone the directory tree by recursively copying `DirectoryNode` children maps and wrapping `byte[]` in new `AtomicReference` per file.
3. Release lock.  
4. Store as immutable `SnapshotEntry(name, timestamp, clonedRoot)`.  
Restore replaces the live root atomically.

### 3.6 Version History
Each `RegularFileNode` maintains a bounded `Deque<FileVersion>` (FIFO eviction at `maxVersions`).  
Every write appends the old content as a new version before overwriting.

### 3.7 Undo / Redo (Command Pattern)
Every mutating operation returns a `ReversibleCommand`.  
`UndoRedoManager` maintains per-session `Deque<ReversibleCommand>` stacks (configurable depth).

---

## 4. Communication Flow

```
Client → FileSystemFacade.createFile("/a/b.txt", content)
   → PermissionChecker.check(identity, parentDir, WRITE)
   → QuotaManager.checkAndReserve(identity, content.length)
   → FileValidator.validate(name, content)
   → ChecksumCalculator.sha256(content)
   → FileService.doCreate(path, content, metadata)
      → DirectoryNode.addChild(name, node)   [write lock]
      → PathIndex.put(path, node)             [ConcurrentHashMap]
   → VersionManager.recordCreation(node)
   → UndoRedoManager.push(DeleteCommand)
   → EventBus.publish(FileCreatedEvent)
   → MetricsRegistry.increment(CREATES)
   → Logger.info("created file", path)
   → return FileDto
```

---

## 5. Failure Recovery

| Failure Scenario | Recovery Strategy |
|-----------------|-------------------|
| Write fails mid-quota-check | Quota reservation rolled back |
| Directory add fails after quota reserved | Quota rolled back, path index not polluted |
| Snapshot store full | `SnapshotLimitExceededException` — no partial state |
| File lock TTL expires | Background sweeper evicts stale lock |
| Restore snapshot to corrupt entry | Validated before swap; exception thrown, live state intact |

---

## 6. Security

- **Permission enforcement** on every API call — no bypass path.
- **Path traversal prevention** — paths normalised; `..` sequences rejected.
- **Symbolic link loop detection** — max hop count (32) before `CyclicLinkException`.
- **Lock ownership** — only the locking identity can unlock.

---

## 7. Scalability

### Current (in-process, single JVM)
- Handles millions of nodes; bounded by heap.
- ConcurrentHashMap default concurrency level = 16 stripes; tunable.

### Future Distributed Path
- Replace `InMemoryNodeRepository` with a distributed KV store (e.g., Redis, RocksDB).
- Replace event bus with Kafka topics for cross-node change propagation.
- Partition path space by prefix hash for horizontal scaling.
- Consensus (Raft) for snapshot atomicity across nodes.

---

## 8. Tradeoffs & Alternative Designs

| Decision | Chosen | Alternative | Why |
|----------|--------|-------------|-----|
| Content storage | `byte[]` in `AtomicReference` | `ByteBuffer` / chunked list | Simplicity; for large files, chunked is better |
| Path index | `ConcurrentHashMap<String, Node>` | Pure tree traversal | O(1) lookup vs O(depth) — index wins at scale |
| Directory locking | Per-directory `ReadWriteLock` | Global lock | Fine-grained = higher throughput |
| Snapshot | Deep clone | Copy-on-write with diff tracking | Deep clone is simpler; CoW is more memory-efficient |
| Undo/Redo | Command objects | Event sourcing replay | Commands simpler for bounded history |
| Permissions | Unix-style bits | ACL list | Bits are O(1) check; ACL is richer but heavier |
