# Testing Strategy — In-Memory File Storage System

## 1. Testing Philosophy

- Every public class and every non-trivial private method has a corresponding test.
- Tests are the living specification — they document expected behaviour, not implementation details.
- No `Thread.sleep()` in concurrency tests — use `CountDownLatch`, `CyclicBarrier`, `Phaser`.
- No mocking of value objects — only mock service boundaries.

---

## 2. Test Pyramid

```
         ┌────────────────────┐
         │   Performance      │  ← Throughput benchmarks (JMH-style manual)
         ├────────────────────┤
         │   Concurrency      │  ← Race conditions, deadlock, starvation
         ├────────────────────┤
         │   Integration      │  ← End-to-end via FileSystemFacade
         ├────────────────────┤
         │   Unit             │  ← Each class in isolation
         └────────────────────┘
```

---

## 3. Unit Tests

### 3.1 Domain Layer
- `PermissionTest` — verify 9-bit masks for all owner/group/other combinations
- `FileMetadataTest` — verify immutability: `withModifiedAt` returns new record, original unchanged
- `PathUtilsTest` — all valid/invalid path patterns, traversal attacks, edge cases
- `ChecksumCalculatorTest` — SHA-256 correctness, determinism, empty input

### 3.2 Core Services (mocked repositories)
- `FileServiceImplTest`
  - `createFile` — happy path, duplicate path, permission denied, quota exceeded
  - `writeFile` — happy path, locked file, quota rollback on failure
  - `appendFile` — concurrent append atomicity (single-thread: verify content)
  - `deleteFile` — soft delete moves to trash, hard delete removes permanently
  - `moveFile` — updates path index; source removed, destination created
  - `copyFile` — creates independent copy; source unchanged

- `DirectoryServiceImplTest`
  - `createDirectory` — nested creation, duplicate, permission check
  - `deleteDirectory` — empty OK, non-empty throws `DirectoryNotEmptyException`
  - `deleteDirectoryRecursive` — verifies all children and descendants removed
  - `listDirectory` — sorted output, hidden file inclusion flag
  - `printTree` — golden-string comparison against known tree

### 3.3 Lock Manager
- `LockManagerImplTest`
  - Same identity can re-lock (idempotent)
  - Different identity cannot lock already-locked file
  - Lock expires after TTL; another identity can then acquire
  - Unlock with wrong token UUID throws `FileLockExpiredException`

### 3.4 Quota Manager
- `QuotaManagerTest`
  - Reserve + commit sequence tracks correctly
  - Reserve + rollback reverts to prior value
  - Concurrent reservations never over-commit (single-threaded assertion)

### 3.5 Snapshot Service
- `SnapshotServiceTest`
  - Snapshot captures tree at creation time
  - Post-snapshot write does not mutate snapshot
  - Restore replaces live tree; subsequent reads return restored content
  - Duplicate snapshot name throws exception

### 3.6 Search Engine
- `SearchEngineTest`
  - `findByName` — exact, regex, no match
  - `findByExtension` — `.txt`, `.log`, none
  - `SizeSpecification` — min/max bounds, boundary values
  - Composed specification — AND, OR, NOT

### 3.7 Version Manager
- `VersionManagerTest`
  - Each write creates a version
  - `maxVersions` evicts oldest (FIFO)
  - Restore version swaps content correctly

---

## 4. Integration Tests

`FileSystemIntegrationTest` bootstraps a real `FileSystemFacade` with all real implementations (no mocks).

Scenarios:
1. **Full lifecycle** — create → write → read → rename → move → copy → delete → restore
2. **Snapshot roundtrip** — create files → snapshot → mutate → restore → verify original state
3. **Permission enforcement** — Alice creates file; Bob (no write) fails to write
4. **Quota enforcement** — write 10 files totalling quota limit; 11th throws `QuotaExceededException`
5. **Lock lifecycle** — lock → other user write rejected → original unlocks → other user succeeds
6. **Recursive delete** — deep nested tree deleted; path index empty after delete
7. **Tree traversal** — `printTree` on a 3-level tree matches expected string
8. **Symbolic link resolution** — link → target → read returns target content
9. **Version history** — write 5 versions; restore version 2; read returns version 2 content
10. **Undo/Redo** — create file → undo → file gone → redo → file back

---

## 5. Concurrency Tests

### 5.1 Concurrent Readers
```
Setup: 1 file pre-created
Test: 100 threads simultaneously call readFile()
Assert: All reads return identical content; no exception thrown
```

### 5.2 Concurrent Writers (last-write-wins)
```
Setup: 1 file pre-created
Test: 50 threads simultaneously call writeFile() with distinct content
Assert: Final content equals exactly one of the 50 values (no corruption)
```

### 5.3 Concurrent Creates (only one succeeds)
```
Setup: Empty parent directory
Test: 20 threads simultaneously call createFile(same path)
Assert: Exactly 1 succeeds; 19 get PathAlreadyExistsException
```

### 5.4 Concurrent Move (deadlock detection)
```
Setup: Files at /a/x.txt and /b/y.txt
Test: Thread-1 moves /a/x.txt → /b/x.txt; Thread-2 moves /b/y.txt → /a/y.txt
Assert: Both complete without deadlock (timeout = 5s)
```

### 5.5 Quota Accuracy Under Concurrency
```
Setup: Quota = 1000 bytes; file size = 100 bytes
Test: 20 threads simultaneously try to create a file
Assert: At most 10 succeed; total used bytes ≤ 1000
```

### 5.6 Lock Expiry Race
```
Setup: File locked with TTL = 100ms
Test: Thread-1 holds lock; Thread-2 spins waiting; after expiry, Thread-2 acquires
Assert: Thread-2 acquires within 200ms of lock creation; Thread-1 unlock gets FileLockExpiredException
```

---

## 6. Performance Tests

### 6.1 Throughput
```
Goal: ≥ 100,000 createFile operations/second on a single thread
Method: Loop 1,000,000 creates; measure wall-clock time
```

### 6.2 Concurrent Read Throughput
```
Goal: ≥ 500,000 readFile operations/second with 16 threads
Method: 16 threads reading 1 file in a tight loop for 5 seconds
```

### 6.3 Large Tree Search
```
Goal: search() on 100,000-node tree completes in < 500ms
Method: Pre-populate tree; run findByName(".*"); assert duration
```

### 6.4 Snapshot Overhead
```
Goal: snapshot() on 10,000-node tree completes in < 200ms
Method: Populate tree; time createSnapshot(); assert
```

---

## 7. Mocking Strategy

| Class | Mock? | Reason |
|-------|-------|--------|
| `NodeRepository` | Yes (unit tests) | Isolate service from storage |
| `TrashRepository` | Yes (unit tests) | Same |
| `QuotaManager` | Yes (unit tests) | Control quota behavior |
| `LockManager` | Yes (unit tests) | Simulate locked state |
| `EventBus` | Yes (unit tests) | Verify event publication |
| `MetricsRegistry` | Yes (unit tests) | Verify counter increments |
| `PermissionChecker` | Yes (unit tests) | Simulate permission failure |
| `FileMetadata` | No | Value object — use real instance |
| `Permission` | No | Value object |
| `PathUtils` | No | Pure utility |
| `ChecksumCalculator` | No | Deterministic — use real |

---

## 8. Test Coverage Targets

| Layer | Target |
|-------|--------|
| Domain | 95% |
| Core Services | 90% |
| Infrastructure | 80% |
| Facade | 85% |
| Overall | ≥ 85% |

Mutation testing (PIT) target: ≥ 75% mutation kill rate.

---

## 9. Test Naming Convention

```
methodName_scenario_expectedOutcome

Examples:
createFile_whenParentDoesNotExist_throwsDirectoryNotFoundException
writeFile_whenFileLocked_throwsFileLockedException
listDirectory_whenEmpty_returnsEmptyList
snapshot_afterConcurrentWrite_capturesConsistentState
```
