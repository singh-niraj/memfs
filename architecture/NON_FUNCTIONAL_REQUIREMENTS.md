# Non-Functional Requirements

## NFR-1: Performance

| ID | Requirement | Target |
|----|-------------|--------|
| NFR-1.1 | `createFile` / `createDirectory` | O(depth) — path traversal |
| NFR-1.2 | `read` / `write` | O(1) content access after path resolution |
| NFR-1.3 | `list` (immediate children) | O(1) via ConcurrentHashMap |
| NFR-1.4 | `move` / `rename` | O(1) — pointer swap, no copy |
| NFR-1.5 | `search` by name | O(N) depth-first scan; O(log N) with index |
| NFR-1.6 | `snapshot` | O(N) — copy-on-write shallow clone |
| NFR-1.7 | `lock` / `unlock` | O(1) — striped lock table |

## NFR-2: Concurrency

| ID | Requirement |
|----|-------------|
| NFR-2.1 | Concurrent reads on the same file MUST NOT block each other |
| NFR-2.2 | A write on a file MUST NOT block reads of sibling files |
| NFR-2.3 | Directory mutations (add/remove child) use `ReentrantReadWriteLock` |
| NFR-2.4 | File content is stored as `byte[]` wrapped in `AtomicReference` — atomic swap on write |
| NFR-2.5 | Metadata timestamps updated via `AtomicReference<FileMetadata>` (immutable record swap) |
| NFR-2.6 | Global path index uses `ConcurrentHashMap` — lock-free reads |
| NFR-2.7 | Snapshot creation holds a global read lock momentarily then deep-copies |
| NFR-2.8 | Undo/Redo stack is per-session; concurrent sessions are independent |

## NFR-3: Memory

| ID | Requirement |
|----|-------------|
| NFR-3.1 | File content stored as single `byte[]` — no redundant copies in hot path |
| NFR-3.2 | Soft-deleted entries moved to a trash map, not kept in the live tree |
| NFR-3.3 | Snapshots use shallow cloning of directory structure; content shared via reference |
| NFR-3.4 | Version history bounded by configurable `maxVersions` per file |
| NFR-3.5 | Metrics counters use `LongAdder` — low contention |

## NFR-4: Reliability

| ID | Requirement |
|----|-------------|
| NFR-4.1 | All public APIs throw typed exceptions — no raw `RuntimeException` leakage |
| NFR-4.2 | Failed operations leave the system in its pre-operation state (best-effort rollback) |
| NFR-4.3 | Quota checks are atomic — no partial write followed by rejection |
| NFR-4.4 | File lock expiry prevents indefinite blocking (configurable TTL) |

## NFR-5: Observability

| ID | Requirement |
|----|-------------|
| NFR-5.1 | Structured logging via `System.Logger` (JDK 9+ platform logger, zero extra deps) |
| NFR-5.2 | Operation counters exposed via `MetricsRegistry` (reads, writes, errors, quota hits) |
| NFR-5.3 | Per-operation latency tracked in nanoseconds via `OperationTimer` |
| NFR-5.4 | All exceptions logged at WARN or ERROR with operation context |

## NFR-6: Extensibility

| ID | Requirement |
|----|-------------|
| NFR-6.1 | Compression and encryption are Strategy interfaces — swap without recompiling core |
| NFR-6.2 | Search predicates use Specification pattern — composable, open for extension |
| NFR-6.3 | Event system (Observer) — listeners attach without touching core classes |
| NFR-6.4 | New node types (e.g., pipe, device) extend `FileSystemNode` sealed hierarchy |

## NFR-7: Testability

| ID | Requirement |
|----|-------------|
| NFR-7.1 | All dependencies injected via constructor — no static coupling |
| NFR-7.2 | Every service interface mockable with Mockito |
| NFR-7.3 | Concurrency tests use `CountDownLatch` and `CyclicBarrier` for determinism |
| NFR-7.4 | Integration tests bootstrap a fresh `FileSystem` instance per test |
