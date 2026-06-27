# Concurrency Design — In-Memory File Storage System

## 1. Design Goals

| Goal | Mechanism |
|------|-----------|
| Concurrent reads never block each other | `ReadWriteLock` read side; `AtomicReference` |
| Writes on different directories don't block | Per-directory `ReentrantReadWriteLock` |
| File content swap is atomic | `AtomicReference<byte[]>` CAS |
| Metadata update is atomic | `AtomicReference<FileMetadata>` immutable record swap |
| Global operations (snapshot/restore) don't corrupt state | `StampedLock` optimistic/pessimistic global lock |
| Deadlock impossible | Lock ordering protocol (lexicographic path order) |
| Quota is accurate under concurrent writes | `LongAdder` + `AtomicLong` CAS for reservation |

---

## 2. Lock Inventory

| Resource | Lock Type | Scope | Why |
|----------|-----------|-------|-----|
| `DirectoryNode.children` | `ReentrantReadWriteLock` | Per directory | High read:write ratio |
| `RegularFileNode.content` | `AtomicReference` | Per file | Lock-free atomic swap |
| `RegularFileNode.metadata` | `AtomicReference` | Per file | Immutable record swap |
| `RegularFileNode.versions` | `ReentrantLock` | Per file | Version deque is not thread-safe |
| `NodeRepository` (path index) | `ConcurrentHashMap` | Global | Built-in segment locking |
| `TrashRepository` | `ConcurrentHashMap` | Global | Same |
| `LockManager.lockTable` | `ConcurrentHashMap.compute` | Per path | Atomic check-and-set |
| `SnapshotStore` | `ConcurrentHashMap` | Global | Same |
| Global filesystem | `StampedLock` | Singleton | Snapshot / restore only |
| `UndoRedoManager.stacks` | `ReentrantLock` | Per session | Session-local |
| `QuotaTracker` | `LongAdder` + `AtomicLong` | Per identity | High-write counter |

---

## 3. Lock Ordering Protocol (Deadlock Prevention)

**Rule**: When acquiring multiple directory locks simultaneously, always acquire them in **lexicographic order** by absolute path.

**Example — moveFile("/a/foo.txt", "/b/foo.txt")**:
```
paths = ["/a", "/b"]  →  sorted → ["/a", "/b"]
lock("/a".writeLock)
lock("/b".writeLock)
... perform move ...
unlock("/b".writeLock)
unlock("/a".writeLock)
```

**Example — moveFile("/b/bar.txt", "/a/bar.txt")**:
```
paths = ["/b", "/a"]  →  sorted → ["/a", "/b"]
lock("/a".writeLock)   ← same order as above
lock("/b".writeLock)
... perform move ...
```

This ensures that two concurrent cross-directory moves can never deadlock.

---

## 4. File Content — Lock-Free Write

```java
// Write is atomic — no explicit lock needed
void writeContent(byte[] newContent) {
    byte[] old;
    do {
        old = content.get();
    } while (!content.compareAndSet(old, newContent));
    // AtomicReference.set() is actually sufficient (no CAS loop needed)
    // CAS loop shown for illustration of the pattern
}
```

In practice: `content.set(newContent)` is sufficient because `set()` is a volatile write — it happens-before any subsequent `get()`. CAS is used only for append (read-modify-write).

**Append is synchronised at the node level** because it is a read-modify-write that must be atomic:
```java
synchronized void append(byte[] extra) {
    byte[] current = content.get();
    byte[] combined = Arrays.copyOf(current, current.length + extra.length);
    System.arraycopy(extra, 0, combined, current.length, extra.length);
    content.set(combined);
}
```

---

## 5. Metadata — Immutable Record Swap

`FileMetadata` is a Java `record` — inherently immutable. Updates use `AtomicReference.updateAndGet()`:

```java
void touchModified(Instant now) {
    metadata.updateAndGet(m -> m.withModifiedAt(now).withAccessedAt(now));
}
```

No lock needed. The new record is fully constructed before being published. Any reader sees either the old or the new record — never a partial update.

---

## 6. Global Snapshot Lock (`StampedLock`)

`StampedLock` is used at the filesystem level for snapshot and restore.

**Snapshot** (read stamp — allows concurrent reads, blocks restore):
```java
long stamp = globalLock.readLock();
try {
    DirectoryNode cloned = treeCloner.deepClone(root);
    snapshotStore.put(name, new SnapshotEntry(name, cloned));
} finally {
    globalLock.unlockRead(stamp);
}
```

**Restore** (write stamp — exclusive, blocks all operations):
```java
long stamp = globalLock.writeLock();
try {
    nodeRepository.clear();
    nodeRepository.reindex(snapshot.root());
} finally {
    globalLock.unlockWrite(stamp);
}
```

All read/write file operations acquire a **read stamp** (non-exclusive) on the global lock — this allows concurrent normal operations while preventing snapshot/restore from running concurrently with mutations.

---

## 7. Quota — Atomic Reservation

Quota enforcement uses a two-phase protocol to prevent TOCTOU races:

```
Phase 1 — Reserve:
  AtomicLong.updateAndGet(current → current + delta)
  if result > limit: rollback (subtract delta), throw QuotaExceededException

Phase 2 — Commit or Rollback:
  If operation succeeds: quota remains at new level
  If operation fails:    subtract delta (rollback)
```

This ensures quota is never over-committed even under concurrent writes.

---

## 8. Race Condition Analysis

### 8.1 TOCTOU on `createFile`
**Risk**: Check path doesn't exist → another thread creates it before we insert.  
**Mitigation**: `NodeRepository.putIfAbsent()` uses `ConcurrentHashMap.putIfAbsent()` — atomic check-and-insert. Loser gets `PathAlreadyExistsException`.

### 8.2 Double-Delete
**Risk**: Two threads soft-delete the same file.  
**Mitigation**: `RegularFileNode.deleted` is `AtomicBoolean`. `compareAndSet(false, true)` — only one thread wins; the other gets `FileNotFoundException`.

### 8.3 Lock Expiry During Unlock
**Risk**: Lock TTL expires; another thread acquires new lock; original holder tries to unlock.  
**Mitigation**: `FileLockToken` contains `lockId: UUID`. Unlock validates `lockId` matches current lock's `lockId`. Mismatch → `FileLockExpiredException`, not a silent success.

### 8.4 Concurrent Snapshot + Write
**Risk**: Snapshot clones node A, then write modifies A's content before snapshot finishes.  
**Mitigation**: Snapshot holds **global read lock** — write operations also acquire the global read lock. But the global read lock is re-entrant for normals ops... wait:

Actually: writes acquire global **read stamp** (shared). Snapshot also acquires global **read stamp** (shared). Content is `AtomicReference` — the snapshot clones by calling `node.read()` which returns `content.get()`. If a write happens concurrently, it does `content.set(newContent)`. The clone gets either old or new content — both are valid consistent snapshots of that instant. This is acceptable (snapshot is a point-in-time approximation within the global read lock window).

For perfect snapshot consistency, the design can be upgraded to: snapshot acquires global **write stamp** (exclusive) — blocks all mutations. Trade-off: brief global pause.

---

## 9. Parallel Tree Traversal

`listDirectoryRecursive` and `search` use **parallel streams** over the path index for CPU-bound filtering:

```java
nodeRepository.allPaths()
    .parallel()
    .filter(path -> path.startsWith(rootPath))
    .map(nodeRepository::findByPath)
    .filter(Optional::isPresent)
    .map(Optional::get)
    .filter(spec::isSatisfiedBy)
    .map(DtoMapper::toNodeDto)
    .collect(toList());
```

This is safe because:
- Path index iteration is safe on `ConcurrentHashMap` (weakly consistent — new inserts during iteration may or may not appear)
- Node reads are lock-free (`AtomicReference.get()`)
- No mutations happen inside the stream

---

## 10. Future Improvements

| Improvement | Benefit |
|-------------|---------|
| Replace per-directory `ReentrantReadWriteLock` with `StampedLock` | Optimistic reads — zero lock acquisition on uncontended reads |
| Segment the path index by path prefix hash | Reduce contention on global ConcurrentHashMap |
| Add a read-through cache with `ConcurrentHashMap.computeIfAbsent` | Hot file content cached without explicit locking |
| Async event bus with bounded `LinkedBlockingQueue` + thread pool | Decouple event processing from the write hot path |
| Virtual threads (Project Loom) for I/O-heavy operations | Block-cheap I/O without thread pool exhaustion |
