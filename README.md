# In-Memory File Storage System

A production-grade, thread-safe, in-memory file storage engine written in **Java 21**.  
Designed to demonstrate **Staff-Engineer-level** software design: Clean Architecture, SOLID principles, advanced concurrency, and extensible design patterns.

---

## Features

| Category | Capabilities |
|----------|-------------|
| **Files** | Create, Read, Write, Append, Overwrite, Delete (soft/hard), Restore, Move, Copy, Rename |
| **Directories** | Create, Delete, Recursive Delete, Move, List, Recursive List, Tree Print |
| **Metadata** | Owner, Group, Permissions (rwx), Created/Modified/Accessed time, Size, Checksum, Hidden flag, Custom attributes |
| **Links** | Symbolic links with cycle detection, Hard links with reference counting |
| **Locking** | Exclusive file locks with TTL, owner-only unlock |
| **Snapshots** | Named filesystem snapshots, restore, list, delete |
| **Versions** | Per-file write history, version restore, bounded history |
| **Undo/Redo** | Configurable-depth undo/redo stack per session |
| **Search** | Composable specifications: by name (regex), extension, size range, content |
| **Quota** | Per-identity storage quota with atomic enforcement |
| **Hooks** | Pluggable compression strategy, encryption strategy, file validators |
| **Events** | Observer-based event bus — FileCreated, FileDeleted, FileWritten, etc. |
| **Metrics** | Operation counters, per-operation latency tracking |

---

## Architecture

This project uses **Clean Architecture** layering:

```
┌──────────────────────────────────────────────┐
│         API / Facade Layer                   │
│   FileSystemFacade (single entry point)      │
├──────────────────────────────────────────────┤
│         Application Layer                    │
│   Commands, Queries, Handlers, UndoRedo      │
├──────────────────────────────────────────────┤
│         Core Service Layer                   │
│   FileService, DirectoryService,             │
│   LockManager, SnapshotService, QuotaManager │
├──────────────────────────────────────────────┤
│         Domain Layer                         │
│   FileSystemNode (sealed), FileMetadata,     │
│   Permission, FileVersion                    │
├──────────────────────────────────────────────┤
│         Infrastructure Layer                 │
│   InMemoryNodeRepository, TrashRepository,   │
│   SnapshotStore, MetricsRegistry, FsLogger   │
└──────────────────────────────────────────────┘
```

Full design docs in [`architecture/`](architecture/).

---

## Folder Structure

```
memfs/
├── README.md
├── pom.xml
│
├── architecture/
│   ├── REQUIREMENTS.md
│   ├── NON_FUNCTIONAL_REQUIREMENTS.md
│   ├── HLD.md
│   ├── LLD.md
│   ├── CLASS_DIAGRAM.md
│   ├── SEQUENCE_DIAGRAMS.md
│   ├── API_DESIGN.md
│   ├── DESIGN_PATTERNS.md
│   ├── CONCURRENCY.md
│   ├── ERROR_HANDLING.md
│   ├── TESTING.md
│   └── FUTURE_IMPROVEMENTS.md
│
├── src/main/java/com/memfs/
│   ├── api/                        ← FileSystemFacade (public API)
│   ├── application/
│   │   ├── command/                ← Immutable write-intent objects
│   │   ├── query/                  ← Immutable read-intent objects
│   │   └── handler/                ← Command & Query handlers
│   ├── core/
│   │   ├── model/                  ← NodeType enum, core types
│   │   ├── service/                ← FileService, DirectoryService (interfaces + impls)
│   │   ├── repository/             ← NodeRepository, TrashRepository (interfaces)
│   │   ├── validation/             ← FileValidator, ValidationRule chain
│   │   ├── snapshot/               ← SnapshotService, TreeCloner
│   │   ├── versioning/             ← VersionManager
│   │   └── lock/                   ← LockManager, FileLockToken
│   ├── domain/
│   │   ├── file/                   ← RegularFileNode, FileContent, FileVersion
│   │   ├── directory/              ← DirectoryNode
│   │   ├── link/                   ← SymbolicLink, HardLink
│   │   ├── metadata/               ← FileMetadata (immutable record)
│   │   ├── permission/             ← Permission, IdentityContext, PermissionChecker
│   │   └── quota/                  ← QuotaPolicy, QuotaTracker
│   ├── infrastructure/
│   │   ├── storage/                ← InMemoryNodeRepository, InMemoryTrashRepository, SnapshotStore
│   │   ├── metrics/                ← MetricsRegistry, OperationTimer
│   │   └── logging/                ← FsLogger
│   ├── io/
│   │   ├── reader/                 ← FileReader
│   │   └── writer/                 ← FileWriter
│   ├── search/                     ← SearchEngine, FileSpecification, concrete specs
│   ├── event/                      ← EventBus, FileSystemListener, FileSystemEvent
│   └── common/
│       ├── exception/              ← Full exception hierarchy
│       ├── util/                   ← PathUtils, ChecksumCalculator, ClockProvider
│       └── config/                 ← FileSystemConfig
│
└── src/test/java/com/memfs/
    ├── unit/
    │   ├── core/
    │   ├── domain/
    │   ├── search/
    │   └── io/
    ├── integration/
    ├── concurrency/
    └── performance/
```

---

## Technology Stack

| Component | Choice | Reason |
|-----------|--------|--------|
| Language | Java 21 | Records, sealed interfaces, pattern matching |
| Build | Maven | Universal; no Gradle plugin ecosystem needed |
| Testing | JUnit 5 | Parameterized tests, extensions |
| Mocking | Mockito 5 | Best-in-class Java mocking |
| Concurrency | `java.util.concurrent` | Production-grade — no extra deps |
| Logging | `System.Logger` (JDK 9+) | Zero extra dependencies |
| Metrics | Custom `LongAdder` registry | Low-overhead, dep-free |

---

## Design Decisions

| Decision | Why |
|----------|-----|
| Sealed `FileSystemNode` | Compiler-enforced exhaustive type dispatch; documents the closed set of node types |
| `AtomicReference<byte[]>` for content | Lock-free reads; atomic swap on write — no blocking between concurrent file accesses |
| Per-directory `ReentrantReadWriteLock` | Fine-grained locking — reads on siblings don't block each other |
| `ConcurrentHashMap` path index | O(1) path lookup — avoids traversing the tree on every operation |
| Immutable `FileMetadata` record | Thread safety without locks; withers pattern for updates |
| Checked `FileSystemException` | Forces callers to handle failure — appropriate for I/O operations |
| `StampedLock` for global ops | Optimistic reads during snapshot; exclusive write during restore |
| Lexicographic lock ordering | Deadlock prevention for cross-directory moves without a global lock |
| Specification pattern for search | Composable, testable, extensible — avoids monolithic `SearchEngine` methods |

---

## Supported Operations

See [`architecture/API_DESIGN.md`](architecture/API_DESIGN.md) for full API documentation.

Quick reference:
```java
FileSystemConfig config = FileSystemConfig.builder()
    .maxVersionsPerFile(10)
    .defaultQuotaBytes(100 * 1024 * 1024L)  // 100 MB
    .build();

FileSystemFacade fs = FileSystemFactory.create(config);
IdentityContext alice = IdentityContext.of("alice", "engineers");

// Create
FileDto file = fs.createFile("/home/alice/notes.txt", "Hello".getBytes(), alice);

// Write & Read
fs.writeFile("/home/alice/notes.txt", "Updated content".getBytes(), alice);
byte[] content = fs.readFile("/home/alice/notes.txt", alice);

// Snapshot
SnapshotDto snap = fs.snapshot("before-refactor");

// Search
List<NodeDto> results = fs.findByExtension("txt", "/home/alice");

// Lock
FileLockToken token = fs.lock("/home/alice/notes.txt", alice, Duration.ofMinutes(5));
fs.unlock(token, alice);
```

---

## How to Build

```bash
# Requires Java 21+
mvn clean compile
```

## How to Test

```bash
# All tests
mvn test

# Unit tests only
mvn test -pl . -Dtest="**/unit/**/*Test"

# Concurrency tests
mvn test -Dtest="**/concurrency/**/*Test"

# Coverage report
mvn verify jacoco:report
# Report at: target/site/jacoco/index.html
```

---

## Complexity Summary

| Operation | Time | Space |
|-----------|------|-------|
| createFile | O(d) | O(1) |
| readFile | O(n) | O(n) |
| writeFile | O(n) | O(n) |
| deleteFile (soft) | O(1) | O(1) |
| moveFile | O(d) | O(1) |
| copyFile | O(n) | O(n) |
| listDirectory | O(k) | O(k) |
| search | O(N) | O(R) |
| snapshot | O(N) | O(N) |

d = path depth, n = file size, k = children, N = total nodes, R = results

---

## Interview Discussion Points

1. **Why sealed interface over abstract class?**  
   Sealed interface allows multiple inheritance and exhaustive pattern matching in switch. Abstract class locks in an inheritance chain.

2. **Why AtomicReference instead of synchronized block for content?**  
   AtomicReference.set() is a volatile write — O(1), no thread blocking. Synchronized block creates a monitor that all readers must acquire.

3. **How does lock ordering prevent deadlock in moveFile?**  
   Both threads acquiring locks on (A, B) always do so in the same order regardless of move direction. No circular wait possible.

4. **Why ConcurrentHashMap for the path index vs pure tree traversal?**  
   O(1) lookup at the cost of O(N) space. Tree traversal is O(depth) but becomes O(N) for deeply nested structures. The index is the right tradeoff at scale.

5. **Why is FileMetadata a record?**  
   Records are implicitly immutable, serializable, have equals/hashCode/toString. Thread safety comes for free. Wither pattern (withModifiedAt) is clean and explicit.

---

## Lessons Learned

- Sealed interfaces + pattern matching eliminate entire categories of `instanceof` abuse
- Lock ordering (lexicographic) is simpler and more maintainable than lock-free CAS loops for complex operations like move
- Immutable value objects (records) remove an entire class of concurrency bugs — no defensive copying needed on return
- Specification pattern for search makes test cases trivial — each spec is independently testable
- Per-directory locking dramatically outperforms a single global lock under concurrent workloads
