# Future Improvements

## Performance
- Replace per-directory `ReentrantReadWriteLock` with `StampedLock` for optimistic reads
- Chunked file storage (`List<byte[]>`) for large files to reduce GC pressure on writes
- Lazy checksum computation — compute on first read, cache in metadata
- Content-indexed deduplication map: `checksum → byte[]` (one copy shared by duplicates)
- Bloom filter on path index for fast negative lookups before ConcurrentHashMap probe

## Scalability
- Distributed path index via Redis or Apache Ignite
- Raft-based consensus for cross-node snapshot atomicity
- Sharded directory locks by hash bucket rather than per-node
- Partition file tree by path prefix for horizontal scaling

## Features
- POSIX ACL — replace 9-bit with per-identity ACL entries
- Inotify-style file watch API (reactive change events per path)
- Mount points — attach a subtree backed by a real disk directory
- Compression at rest — transparent compress/decompress on write/read
- Encryption at rest — per-file or per-directory key management
- Full-text search index (inverted index over file content)
- Extended attribute namespaces (user.*, security.*, system.*)
- Sparse files — zero regions not stored in memory
- File descriptor table — open/close/seek/tell semantics

## Observability
- Prometheus-compatible metrics endpoint
- OpenTelemetry spans per operation
- Structured JSON logging via SLF4J + Logback
- Per-path access frequency heat map

## Reliability
- Write-ahead log (WAL) for replay-based crash recovery
- Periodic snapshot auto-save to disk for durability
- Checksummed snapshot entries — detect corruption before restore
- Configurable retention policy for version history and snapshots

## Testing
- Property-based testing with jqwik — generate random valid operation sequences
- Chaos testing — randomly inject failures during concurrent operations
- Fuzz testing on path parsing
- Benchmark suite via JMH
