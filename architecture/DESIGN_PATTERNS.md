# Design Patterns — In-Memory File Storage System

---

## 1. Composite Pattern

**Where**: `FileSystemNode` hierarchy — `DirectoryNode` contains `FileSystemNode` children.

**Problem solved**: Treat files and directories uniformly. Clients can call `list()`, `move()`, or `delete()` without checking `instanceof`.

**Why chosen**: The domain is inherently recursive — a directory is-a node that contains nodes. Composite is the canonical pattern for tree structures.

**Advantages**: Uniform interface; recursive algorithms become trivial.

**Disadvantages**: Hard to restrict operations to leaf-only nodes without type checks (mitigated by sealed interface).

**Alternative**: Visitor pattern for type-safe dispatch (we use both).

```
FileSystemNode (sealed interface)
  ├── RegularFileNode  (leaf)
  ├── SymbolicLink     (leaf)
  ├── HardLink         (leaf)
  └── DirectoryNode    (composite — contains FileSystemNode children)
```

---

## 2. Sealed Interface + Pattern Matching (Java 17+/21)

**Where**: `FileSystemNode` sealed interface; `FileSystemEvent` sealed interface.

**Problem solved**: Exhaustive type dispatch without `instanceof` chains. The compiler enforces that all permitted subtypes are handled in a `switch` expression.

**Why chosen**: Java 21 pattern matching in `switch` is the modern replacement for Visitor in many cases, with less boilerplate and compiler-enforced exhaustiveness.

```java
String describe(FileSystemNode node) {
    return switch (node) {
        case RegularFileNode f -> "File: " + f.getName();
        case DirectoryNode  d -> "Dir: "  + d.getName() + " (" + d.listChildren().size() + " children)";
        case SymbolicLink   l -> "Link → " + l.getTargetPath();
        case HardLink       h -> "HardLink: " + h.getName();
    };
}
```

---

## 3. Strategy Pattern

**Where**: `CompressionStrategy`, `EncryptionStrategy`, `FileValidator`.

**Problem solved**: Pluggable algorithms. Swap GZIP for LZ4, or AES for ChaCha20, without touching `FileService`.

**Why chosen**: Open/Closed Principle — services are closed for modification but open for extension via strategy injection.

**Advantages**: Testable in isolation; strategies composable via decorator.

**Disadvantages**: More interfaces; may be overkill if only one implementation ever exists.

**Alternative**: Template Method — used when algorithm skeleton is fixed; Strategy preferred when whole algorithm varies.

```
CompressionStrategy
  ├── NoOpCompressionStrategy   (default)
  ├── GzipCompressionStrategy
  └── Lz4CompressionStrategy    (future)

EncryptionStrategy
  ├── NoOpEncryptionStrategy    (default)
  └── AesEncryptionStrategy
```

---

## 4. Repository Pattern

**Where**: `NodeRepository`, `TrashRepository`, `SnapshotStore`.

**Problem solved**: Decouple the domain/service layer from storage mechanics. Services never call `ConcurrentHashMap.get()` — they call `repository.findByPath()`.

**Why chosen**: Storage is an implementation detail. Swapping to a Redis-backed repository requires zero service changes.

**Alternative**: DAO — similar, but Repository is domain-centric while DAO is table-centric. Repository is preferred in DDD.

---

## 5. Factory + Builder Pattern

**Where**: `FileSystemNodeFactory` creates `RegularFileNode` / `DirectoryNode`; `FileSystemConfig.Builder` constructs immutable config.

**Problem solved**: Construction logic kept out of service classes; constructors stay clean.

**Why chosen**: Node construction involves multiple steps (set metadata, set permission, set content). Builder avoids telescoping constructors.

**Alternative**: Static factory methods on the class itself — simpler but mixes responsibility.

---

## 6. Command Pattern (+ Undo/Redo)

**Where**: `ReversibleCommand` interface; `CreateFileCommand`, `DeleteFileCommand`, `WriteFileCommand`, etc.

**Problem solved**: Encapsulate every mutating operation as an object so it can be stored, undone, and redone.

**Why chosen**: Undo/Redo is naturally modelled as a command stack. Commands are also the CQRS write-side objects.

**Advantages**: Operations are first-class; audit log is trivial; redo stack is natural.

**Disadvantages**: More classes; memory cost of holding command history.

```
ReversibleCommand (interface)
  +execute() → void
  +undo() → void
  +describe() → String
```

---

## 7. Observer / Event Bus Pattern

**Where**: `EventBus`, `FileSystemListener`, `FileSystemEvent` sealed hierarchy.

**Problem solved**: Decouple producers (services) from consumers (metrics, audit log, test spies) without circular dependencies.

**Why chosen**: Services must not know about metrics or logging systems directly.

**Advantages**: New listeners attached without touching services.

**Disadvantages**: Debugging event flows is harder; ordering not guaranteed.

**Alternative**: Spring ApplicationEvent (not available here); Reactor (overkill for in-memory use).

---

## 8. Specification Pattern

**Where**: `FileSpecification` — composable search predicates.

**Problem solved**: Build complex search queries from simple building blocks without bloating `SearchEngine`.

**Why chosen**: Searches like "name contains 'log' AND size > 1KB AND extension = 'txt'" are naturally expressed as composed specifications.

```java
FileSpecification spec = new NameSpecification(".*log.*")
    .and(new SizeSpecification(1024, Long.MAX_VALUE))
    .and(new ExtensionSpecification("txt"));
```

**Alternative**: Predicate<FileSystemNode> — simpler but not named/reusable/testable independently.

---

## 9. Decorator Pattern

**Where**: `CompressionStrategy` can wrap `EncryptionStrategy` — encrypt-then-compress or compress-then-encrypt.

**Problem solved**: Add behaviour (compression, encryption, checksum verification) to I/O without modifying `FileService`.

**Alternative**: Chain of Responsibility — used when exactly one handler should process; Decorator used when all wrappers apply.

---

## 10. Facade Pattern

**Where**: `FileSystemFacade` — single public API surface.

**Problem solved**: Hide the complexity of coordinating `FileService`, `DirectoryService`, `SnapshotService`, `LockManager`, `SearchEngine`. Clients use one class.

**Why chosen**: Simplifies client code; allows internal refactoring without breaking the API contract.

---

## 11. Null Object Pattern

**Where**: `NoOpCompressionStrategy`, `NoOpEncryptionStrategy` — identity transformations.

**Problem solved**: Eliminates `if (compressionStrategy != null)` checks in `FileService`.

**Why chosen**: Follows Open/Closed — adding no-op default is safer than null checks.

---

## 12. Template Method Pattern

**Where**: `AbstractNodeTraversal` — defines the skeleton of a depth-first tree walk; subclasses override `visitFile()` and `visitDirectory()`.

**Problem solved**: `listRecursive`, `printTree`, `reindex` all walk the tree the same way — only what they do at each node differs.

---

## 13. Flyweight Pattern

**Where**: `Permission` records — `Permission.DEFAULT_FILE` and `Permission.DEFAULT_DIR` are shared constants; most nodes reference the same object.

**Problem solved**: Millions of files with the same permission would waste memory if each held a separate `Permission` instance.

---

## 14. Chain of Responsibility Pattern

**Where**: `FileValidator` — a chain of `ValidationRule` implementations (NameLengthRule, IllegalCharacterRule, ContentSizeRule, ExtensionWhitelistRule).

**Problem solved**: Validation rules are independent; new rules plug in without touching existing ones.

---

## 15. Proxy Pattern (future)

**Where**: A `CachingNodeRepository` proxy could transparently cache hot path lookups in front of a remote store.

**Problem solved**: Transparent caching without modifying `NodeRepository` interface or callers.

---

## 16. Mediator Pattern

**Where**: `UndoRedoManager` mediates between the facade and command objects — services do not talk to the undo stack directly.

---

## 17. Singleton (justified)

**Where**: `MetricsRegistry` — one global metrics sink per JVM.

**Justification**: Metrics are a cross-cutting concern; multiple registries would produce split counters. Injected via DI, not `getInstance()` — testable.

**Anti-pattern avoided**: Singleton accessed via static `getInstance()` throughout the codebase — instead it is constructed once in the composition root and injected everywhere.
