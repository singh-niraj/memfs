# Sequence Diagrams — In-Memory File Storage System

## 1. Create File

```mermaid
sequenceDiagram
    participant C as Client
    participant F as FileSystemFacade
    participant PC as PermissionChecker
    participant Q as QuotaManager
    participant V as FileValidator
    participant CS as ChecksumCalculator
    participant FS as FileServiceImpl
    participant D as DirectoryNode
    participant R as NodeRepository
    participant UM as UndoRedoManager
    participant EB as EventBus
    participant M as MetricsRegistry

    C->>F: createFile(path, content, identity)
    F->>PC: requireWrite(parentDir, identity)
    alt Permission denied
        PC-->>F: PermissionDeniedException
        F-->>C: throws PermissionDeniedException
    end
    F->>Q: checkAndReserve(identity, content.length)
    alt Quota exceeded
        Q-->>F: QuotaExceededException
        F-->>C: throws QuotaExceededException
    end
    F->>V: validate(name, content)
    F->>CS: sha256(content)
    CS-->>F: checksum
    F->>FS: doCreateFile(cmd)
    FS->>D: addChild(name, newNode) [write lock]
    D-->>FS: ok
    FS->>R: save(path, node)
    R-->>FS: ok
    FS-->>F: RegularFileNode
    F->>Q: commit(identity, sizeBytes)
    F->>UM: push(DeleteFileCommand)
    F->>EB: publish(FileCreatedEvent)
    F->>M: increment(CREATES)
    F-->>C: FileDto
```

---

## 2. Delete File

```mermaid
sequenceDiagram
    participant C as Client
    participant F as FileSystemFacade
    participant PC as PermissionChecker
    participant LM as LockManager
    participant FS as FileServiceImpl
    participant D as DirectoryNode
    participant R as NodeRepository
    participant TR as TrashRepository
    participant Q as QuotaManager
    participant EB as EventBus

    C->>F: deleteFile(path, softDelete=true, identity)
    F->>R: findByPath(path)
    alt Not found
        R-->>F: empty
        F-->>C: throws FileNotFoundException
    end
    F->>PC: requireWrite(node, identity)
    F->>LM: checkNotLocked(path, identity)
    alt File locked by another
        LM-->>F: FileLockedException
        F-->>C: throws FileLockedException
    end
    F->>FS: doDelete(path, softDelete, identity)
    alt softDelete = true
        FS->>D: removeChild(name) [write lock]
        FS->>R: delete(path)
        FS->>TR: trash(path, TrashedEntry)
        FS->>Q: release(identity, sizeBytes)
    else hardDelete
        FS->>D: removeChild(name) [write lock]
        FS->>R: delete(path)
        note over FS: content GC'd by JVM
    end
    F->>EB: publish(FileDeletedEvent)
    F-->>C: void
```

---

## 3. Move File

```mermaid
sequenceDiagram
    participant C as Client
    participant F as FileSystemFacade
    participant PC as PermissionChecker
    participant LM as LockManager
    participant FS as FileServiceImpl
    participant SD as SourceDirectoryNode
    participant DD as DestDirectoryNode
    participant R as NodeRepository

    C->>F: moveFile(srcPath, dstPath, identity)
    F->>R: findByPath(srcPath)
    F->>R: findByPath(dstParent)
    F->>PC: requireWrite(srcParent, identity)
    F->>PC: requireWrite(dstParent, identity)
    F->>LM: checkNotLocked(srcPath, identity)
    note over FS: Acquire locks in lexicographic order to prevent deadlock
    FS->>SD: acquireWriteLock()
    FS->>DD: acquireWriteLock()
    FS->>SD: removeChild(srcName)
    FS->>DD: addChild(dstName, node)
    FS->>R: delete(srcPath)
    FS->>R: save(dstPath, node)
    note over FS: Update absolutePath on node and all descendants
    FS->>DD: releaseWriteLock()
    FS->>SD: releaseWriteLock()
    F-->>C: FileDto (new path)
```

---

## 4. Snapshot

```mermaid
sequenceDiagram
    participant C as Client
    participant F as FileSystemFacade
    participant SS as SnapshotService
    participant GL as GlobalStampedLock
    participant T as TreeCloner
    participant Store as SnapshotStore

    C->>F: snapshot(name)
    F->>Store: exists(name)
    alt Already exists
        F-->>C: PathAlreadyExistsException
    end
    F->>SS: createSnapshot(name)
    SS->>GL: acquireReadStamp()
    SS->>T: deepClone(root)
    note over T: Recursively clones DirectoryNodes<br/>Wraps byte[] in new AtomicReference per file<br/>Copies FileMetadata records (already immutable)
    T-->>SS: clonedRoot
    SS->>GL: releaseStamp()
    SS->>Store: put(name, SnapshotEntry(name, now, clonedRoot, nodeCount))
    Store-->>SS: ok
    SS-->>F: SnapshotDto
    F-->>C: SnapshotDto
```

---

## 5. Restore Snapshot

```mermaid
sequenceDiagram
    participant C as Client
    participant F as FileSystemFacade
    participant SS as SnapshotService
    participant Store as SnapshotStore
    participant GL as GlobalStampedLock
    participant R as NodeRepository

    C->>F: restore(snapshotName)
    F->>Store: get(snapshotName)
    alt Not found
        F-->>C: SnapshotNotFoundException
    end
    F->>SS: restoreSnapshot(snapshotName)
    SS->>GL: acquireWriteStamp()
    SS->>R: clear()
    SS->>R: reindex(snapshotEntry.root)
    note over SS: Walk cloned tree; re-insert all paths into ConcurrentHashMap
    SS->>GL: releaseStamp()
    SS-->>F: void
    F-->>C: void
```

---

## 6. Search

```mermaid
sequenceDiagram
    participant C as Client
    participant F as FileSystemFacade
    participant SE as SearchEngine
    participant R as NodeRepository
    participant Spec as FileSpecification

    C->>F: search(spec, rootPath)
    F->>SE: search(spec, rootPath)
    SE->>R: allPaths()
    note over SE: Parallel stream over path index<br/>Filter by rootPath prefix<br/>Evaluate spec.isSatisfiedBy(node)
    loop For each matching node
        SE->>Spec: isSatisfiedBy(node)
        alt Matches
            SE->>SE: collect NodeDto
        end
    end
    SE-->>F: List~NodeDto~
    F-->>C: List~NodeDto~
```

---

## 7. Copy File

```mermaid
sequenceDiagram
    participant C as Client
    participant F as FileSystemFacade
    participant PC as PermissionChecker
    participant Q as QuotaManager
    participant FS as FileServiceImpl
    participant R as NodeRepository
    participant CS as ChecksumCalculator

    C->>F: copyFile(srcPath, dstPath, identity)
    F->>R: findByPath(srcPath)
    F->>PC: requireRead(srcNode, identity)
    F->>PC: requireWrite(dstParent, identity)
    F->>Q: checkAndReserve(identity, srcSize)
    F->>FS: doCopy(srcNode, dstPath, identity)
    FS->>FS: Arrays.copyOf(srcContent)
    FS->>CS: sha256(copiedContent)
    FS->>FS: buildNewNode(dstName, copiedContent, metadata)
    FS->>R: save(dstPath, newNode)
    FS->>Q: commit(identity, srcSize)
    F-->>C: FileDto
```

---

## 8. Rename File

```mermaid
sequenceDiagram
    participant C as Client
    participant F as FileSystemFacade
    participant PC as PermissionChecker
    participant LM as LockManager
    participant FS as FileServiceImpl
    participant D as DirectoryNode
    participant R as NodeRepository

    C->>F: renameFile(path, newName, identity)
    F->>R: findByPath(path)
    F->>PC: requireWrite(parentDir, identity)
    F->>LM: checkNotLocked(path, identity)
    F->>FS: doRename(path, newName, identity)
    FS->>D: acquireWriteLock()
    FS->>D: removeChild(oldName)
    FS->>D: addChild(newName, node)
    FS->>R: delete(oldPath)
    FS->>R: save(newPath, node)
    note over FS: node.absolutePath updated in-place
    FS->>D: releaseWriteLock()
    F-->>C: FileDto
```

---

## 9. Lock File

```mermaid
sequenceDiagram
    participant C as Client
    participant F as FileSystemFacade
    participant LM as LockManagerImpl
    participant R as NodeRepository

    C->>F: lock(path, identity, ttl)
    F->>R: findByPath(path)
    alt Not found
        F-->>C: FileNotFoundException
    end
    F->>LM: lock(path, identity, ttl)
    LM->>LM: lockTable.compute(path, ...)
    alt Already locked by another
        LM-->>F: FileLockedException
        F-->>C: throws FileLockedException
    end
    LM->>LM: create FileLockToken(UUID, path, owner, expiresAt)
    LM->>LM: schedule expiry cleanup
    LM-->>F: FileLockToken
    F-->>C: FileLockToken
```

---

## 10. Unlock File

```mermaid
sequenceDiagram
    participant C as Client
    participant F as FileSystemFacade
    participant LM as LockManagerImpl

    C->>F: unlock(token, identity)
    F->>LM: unlock(token, identity)
    LM->>LM: validate token.owner == identity
    alt Owner mismatch
        LM-->>F: PermissionDeniedException
        F-->>C: throws PermissionDeniedException
    end
    LM->>LM: validate token not expired
    LM->>LM: lockTable.remove(path, token)
    LM-->>F: void
    F-->>C: void
```
