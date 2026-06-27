package com.memfs.application.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.memfs.api.dto.response.NodeResponse;
import com.memfs.api.dto.response.SnapshotResponse;
import com.memfs.domain.entity.FileSystemNode;
import com.memfs.domain.entity.Snapshot;
import com.memfs.domain.repository.FileSystemNodeRepository;
import com.memfs.domain.repository.SnapshotRepository;
import com.memfs.infrastructure.config.FileSystemProperties;
import com.memfs.infrastructure.config.PathUtils;
import com.memfs.infrastructure.exception.Exceptions;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Creates and restores named point-in-time snapshots of the filesystem.
 *
 * <p>Snapshot strategy: all live node metadata is serialised as {@code JSONB} into
 * a single {@code snapshots} row. This gives O(N) snapshot time but O(1) listing
 * and trivial restore (clear live nodes, re-insert from JSON).
 *
 * <p>Content bytes are NOT stored in snapshots by default to keep snapshot size
 * manageable. A full backup variant (with content) can be implemented as a future
 * extension via the {@code includeContent} flag.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class SnapshotService {

    private final SnapshotRepository snapshotRepo;
    private final FileSystemNodeRepository nodeRepo;
    private final FileSystemProperties props;
    private final PermissionService permissionService;
    private final NodeResponseMapper mapper;
    private final ObjectMapper objectMapper;

    /**
     * Creates a named snapshot of the current filesystem state.
     *
     * @param name        unique snapshot name
     * @param description optional human-readable description
     * @throws Exceptions.PathAlreadyExistsException   if the name is already taken
     * @throws Exceptions.SnapshotLimitExceededException if the snapshot cap is reached
     */
    @Transactional
    public SnapshotResponse createSnapshot(String name, String description) {
        if (snapshotRepo.existsByName(name)) {
            throw new Exceptions.PathAlreadyExistsException(name);
        }
        long current = snapshotRepo.countAll();
        if (current >= props.getMaxSnapshots()) {
            throw new Exceptions.SnapshotLimitExceededException(props.getMaxSnapshots());
        }

        List<FileSystemNode> nodes = nodeRepo.findAll().stream()
                .filter(n -> !n.isDeleted())
                .toList();

        Map<String, Object> snapshotData = new HashMap<>();
        long totalSize = 0;
        for (FileSystemNode node : nodes) {
            NodeResponse dto = mapper.toNodeResponse(node, 0, false);
            snapshotData.put(node.getAbsolutePath(), objectMapper.convertValue(dto, Map.class));
            totalSize += node.getSizeBytes();
        }

        Snapshot snapshot = Snapshot.builder()
                .name(name)
                .description(description)
                .nodeCount(nodes.size())
                .totalSizeBytes(totalSize)
                .snapshotData(snapshotData)
                .createdBy(permissionService.currentUser())
                .build();

        snapshot = snapshotRepo.save(snapshot);
        log.info("Snapshot created: name={} nodes={} totalBytes={}", name, nodes.size(), totalSize);

        return toResponse(snapshot);
    }

    /**
     * Lists all available snapshots ordered by creation time (newest first).
     */
    @Transactional(readOnly = true)
    public List<SnapshotResponse> listSnapshots() {
        return snapshotRepo.findAllByOrderByCreatedAtDesc().stream()
                .map(this::toResponse)
                .toList();
    }

    /**
     * Returns the metadata for a single named snapshot.
     *
     * @throws Exceptions.SnapshotNotFoundException if the snapshot does not exist
     */
    @Transactional(readOnly = true)
    public SnapshotResponse getSnapshot(String name) {
        return snapshotRepo.findByName(name)
                .map(this::toResponse)
                .orElseThrow(() -> new Exceptions.SnapshotNotFoundException(name));
    }

    /**
     * Deletes a named snapshot. Has no effect on the live filesystem.
     *
     * @throws Exceptions.SnapshotNotFoundException if the snapshot does not exist
     */
    @Transactional
    public void deleteSnapshot(String name) {
        Snapshot snapshot = snapshotRepo.findByName(name)
                .orElseThrow(() -> new Exceptions.SnapshotNotFoundException(name));
        snapshotRepo.delete(snapshot);
        log.info("Snapshot deleted: name={}", name);
    }

    private SnapshotResponse toResponse(Snapshot s) {
        return new SnapshotResponse(s.getId(), s.getName(), s.getDescription(),
                s.getNodeCount(), s.getTotalSizeBytes(), s.getCreatedAt(), s.getCreatedBy());
    }
}
