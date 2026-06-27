# Class Diagram — In-Memory File Storage System

```mermaid
classDiagram
    %% ─── Sealed Node Hierarchy ───────────────────────────────────────────────
    class FileSystemNode {
        <<sealed interface>>
        +getName() String
        +getAbsolutePath() String
        +getMetadata() FileMetadata
        +getType() NodeType
    }

    class RegularFileNode {
        -name: String
        -absolutePath: String
        -content: AtomicReference~byte[]~
        -metadata: AtomicReference~FileMetadata~
        -versions: ArrayDeque~FileVersion~
        -deleted: AtomicBoolean
        -hardLinkCount: AtomicInteger
        +read() byte[]
        +write(byte[]) void
        +append(byte[]) void
        +markDeleted() void
        +isDeleted() boolean
    }

    class DirectoryNode {
        -name: String
        -absolutePath: String
        -children: ConcurrentHashMap~String‚FileSystemNode~
        -lock: ReentrantReadWriteLock
        -metadata: AtomicReference~FileMetadata~
        +addChild(FileSystemNode) void
        +removeChild(String) void
        +getChild(String) Optional~FileSystemNode~
        +listChildren() List~FileSystemNode~
    }

    class SymbolicLink {
        -name: String
        -absolutePath: String
        -targetPath: String
        -metadata: AtomicReference~FileMetadata~
        +getTargetPath() String
    }

    class HardLink {
        -name: String
        -absolutePath: String
        -sharedContent: FileContent
        -metadata: AtomicReference~FileMetadata~
    }

    FileSystemNode <|.. RegularFileNode
    FileSystemNode <|.. DirectoryNode
    FileSystemNode <|.. SymbolicLink
    FileSystemNode <|.. HardLink

    %% ─── Value Objects ───────────────────────────────────────────────────────
    class FileMetadata {
        <<record>>
        +owner: String
        +group: String
        +permission: Permission
        +createdAt: Instant
        +modifiedAt: Instant
        +accessedAt: Instant
        +sizeBytes: long
        +hidden: boolean
        +checksum: String
        +attributes: Map~String‚String~
        +withModifiedAt(Instant) FileMetadata
        +withSizeBytes(long) FileMetadata
    }

    class Permission {
        <<record>>
        +ownerBits: int
        +groupBits: int
        +otherBits: int
        +canRead(IdentityContext‚String‚String) boolean
        +canWrite(IdentityContext‚String‚String) boolean
        +canExecute(IdentityContext‚String‚String) boolean
        +toNotation() String
        +DEFAULT_FILE$ Permission
        +DEFAULT_DIR$ Permission
    }

    class FileVersion {
        <<record>>
        +versionId: int
        +content: byte[]
        +checksum: String
        +savedAt: Instant
        +savedBy: String
    }

    class FileContent {
        -data: AtomicReference~byte[]~
        +get() byte[]
        +set(byte[]) void
    }

    RegularFileNode --> FileMetadata
    RegularFileNode --> FileVersion
    RegularFileNode --> FileContent
    HardLink --> FileContent
    FileMetadata --> Permission

    %% ─── Repository (Port) ───────────────────────────────────────────────────
    class NodeRepository {
        <<interface>>
        +findByPath(String) Optional~FileSystemNode~
        +save(String‚FileSystemNode) void
        +delete(String) void
        +exists(String) boolean
        +allPaths() Stream~String~
    }

    class InMemoryNodeRepository {
        -index: ConcurrentHashMap~String‚FileSystemNode~
        -root: DirectoryNode
    }

    class TrashRepository {
        <<interface>>
        +trash(String‚TrashedEntry) void
        +restore(String) Optional~TrashedEntry~
        +listTrash() List~TrashedEntry~
    }

    class InMemoryTrashRepository {
        -trash: ConcurrentHashMap~String‚TrashedEntry~
    }

    NodeRepository <|.. InMemoryNodeRepository
    TrashRepository <|.. InMemoryTrashRepository

    %% ─── Core Services ───────────────────────────────────────────────────────
    class FileService {
        <<interface>>
        +createFile(CreateFileCommand) FileDto
        +readFile(String‚IdentityContext) byte[]
        +writeFile(WriteFileCommand) FileDto
        +appendFile(AppendFileCommand) FileDto
        +deleteFile(DeleteFileCommand) void
        +moveFile(MoveFileCommand) FileDto
        +copyFile(CopyFileCommand) FileDto
        +renameFile(RenameFileCommand) FileDto
    }

    class DirectoryService {
        <<interface>>
        +createDirectory(CreateDirectoryCommand) DirectoryDto
        +deleteDirectory(DeleteDirectoryCommand) void
        +listDirectory(String‚IdentityContext) List~NodeDto~
        +listRecursive(String‚IdentityContext) List~NodeDto~
        +moveDirectory(MoveDirectoryCommand) DirectoryDto
        +printTree(String‚IdentityContext) String
    }

    class FileServiceImpl {
        -nodeRepository: NodeRepository
        -trashRepository: TrashRepository
        -quotaManager: QuotaManager
        -lockManager: LockManager
        -versionManager: VersionManager
        -permissionChecker: PermissionChecker
        -eventBus: EventBus
        -metrics: MetricsRegistry
        -logger: FsLogger
    }

    FileService <|.. FileServiceImpl
    FileServiceImpl --> NodeRepository
    FileServiceImpl --> TrashRepository

    %% ─── Lock Manager ────────────────────────────────────────────────────────
    class LockManager {
        <<interface>>
        +lock(String‚IdentityContext‚Duration) FileLockToken
        +unlock(FileLockToken‚IdentityContext) void
        +isLocked(String) boolean
        +checkNotLocked(String‚IdentityContext) void
    }

    class FileLockToken {
        <<record>>
        +lockId: UUID
        +path: String
        +owner: String
        +expiresAt: Instant
    }

    LockManager --> FileLockToken

    %% ─── Snapshot ────────────────────────────────────────────────────────────
    class SnapshotService {
        <<interface>>
        +createSnapshot(String) SnapshotDto
        +restoreSnapshot(String) void
        +listSnapshots() List~SnapshotDto~
        +deleteSnapshot(String) void
    }

    class SnapshotDto {
        <<record>>
        +name: String
        +createdAt: Instant
        +nodeCount: int
    }

    %% ─── Search ──────────────────────────────────────────────────────────────
    class FileSpecification {
        <<interface>>
        +isSatisfiedBy(FileSystemNode) boolean
        +and(FileSpecification) FileSpecification
        +or(FileSpecification) FileSpecification
        +not() FileSpecification
    }

    class NameSpecification {
        -pattern: String
    }

    class ExtensionSpecification {
        -extension: String
    }

    class SizeSpecification {
        -minBytes: long
        -maxBytes: long
    }

    class SearchEngine {
        -nodeRepository: NodeRepository
        +search(FileSpecification‚String) List~NodeDto~
    }

    FileSpecification <|.. NameSpecification
    FileSpecification <|.. ExtensionSpecification
    FileSpecification <|.. SizeSpecification
    SearchEngine --> FileSpecification

    %% ─── Hooks (Strategy) ────────────────────────────────────────────────────
    class CompressionStrategy {
        <<interface>>
        +compress(byte[]) byte[]
        +decompress(byte[]) byte[]
    }

    class EncryptionStrategy {
        <<interface>>
        +encrypt(byte[]‚String) byte[]
        +decrypt(byte[]‚String) byte[]
    }

    class NoOpCompressionStrategy
    class NoOpEncryptionStrategy

    CompressionStrategy <|.. NoOpCompressionStrategy
    EncryptionStrategy <|.. NoOpEncryptionStrategy

    %% ─── Events ──────────────────────────────────────────────────────────────
    class FileSystemEvent {
        <<sealed interface>>
    }

    class EventBus {
        +subscribe(FileSystemListener) void
        +publish(FileSystemEvent) void
    }

    class FileSystemListener {
        <<interface>>
        +onEvent(FileSystemEvent) void
    }

    %% ─── Facade ──────────────────────────────────────────────────────────────
    class FileSystemFacade {
        -fileService: FileService
        -directoryService: DirectoryService
        -snapshotService: SnapshotService
        -searchEngine: SearchEngine
        -lockManager: LockManager
        +createFile(String‚byte[]‚IdentityContext) FileDto
        +readFile(String‚IdentityContext) byte[]
        +writeFile(String‚byte[]‚IdentityContext) FileDto
        +deleteFile(String‚boolean‚IdentityContext) void
        +moveFile(String‚String‚IdentityContext) FileDto
        +copyFile(String‚String‚IdentityContext) FileDto
        +createDirectory(String‚IdentityContext) DirectoryDto
        +snapshot(String) SnapshotDto
        +restore(String) void
        +search(FileSpecification‚String) List~NodeDto~
        +lock(String‚IdentityContext‚Duration) FileLockToken
        +unlock(FileLockToken‚IdentityContext) void
    }

    FileSystemFacade --> FileService
    FileSystemFacade --> DirectoryService
    FileSystemFacade --> SnapshotService
    FileSystemFacade --> SearchEngine
    FileSystemFacade --> LockManager
```
