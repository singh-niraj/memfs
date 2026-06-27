package com.memfs.application.service;

import com.memfs.api.dto.request.CreateFileRequest;
import com.memfs.api.dto.request.WriteFileRequest;
import com.memfs.api.dto.response.FileContentResponse;
import com.memfs.api.dto.response.NodeResponse;
import com.memfs.api.dto.response.VersionResponse;
import com.memfs.domain.entity.*;
import com.memfs.domain.enums.NodeType;
import com.memfs.domain.repository.*;
import com.memfs.infrastructure.config.ChecksumCalculator;
import com.memfs.infrastructure.config.FileSystemProperties;
import com.memfs.infrastructure.config.PathUtils;
import com.memfs.infrastructure.exception.Exceptions;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

/**
 * Core service orchestrating all file lifecycle operations.
 *
 * <p>Every public method follows the same safety protocol:
 * <ol>
 *   <li>Validate path and inputs</li>
 *   <li>Resolve node from repository</li>
 *   <li>Enforce permissions</li>
 *   <li>Assert lock status</li>
 *   <li>Check quota</li>
 *   <li>Mutate state within a transaction</li>
 *   <li>Return immutable response DTO</li>
 * </ol>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class FileService {

    private final FileSystemNodeRepository nodeRepo;
    private final FileContentRepository contentRepo;
    private final FileVersionRepository versionRepo;
    private final QuotaUsageRepository quotaRepo;
    private final PermissionService permissionService;
    private final QuotaService quotaService;
    private final LockService lockService;
    private final ChecksumCalculator checksumCalc;
    private final FileSystemProperties props;
    private final NodeResponseMapper mapper;

    // ─── Create ──────────────────────────────────────────────────────────────

    /**
     * Creates a new regular file at the specified absolute path.
     *
     * @throws Exceptions.InvalidPathException        if path is invalid
     * @throws Exceptions.DirectoryNotFoundException  if the parent directory does not exist
     * @throws Exceptions.PathAlreadyExistsException  if a node already exists at that path
     * @throws Exceptions.PermissionDeniedException   if caller lacks WRITE on parent
     * @throws Exceptions.QuotaExceededException      if size exceeds quota
     */
    @Transactional
    public NodeResponse createFile(CreateFileRequest request) {
        PathUtils.validate(request.path());
        PathUtils.validateName(PathUtils.fileName(request.path()));

        String parentPath = PathUtils.parentPath(request.path());
        FileSystemNode parent = resolveDirectory(parentPath);
        permissionService.requireWrite(parent);

        if (nodeRepo.existsByAbsolutePathAndDeletedFalse(request.path())) {
            throw new Exceptions.PathAlreadyExistsException(request.path());
        }

        byte[] content = decodeBase64(request.contentBase64());
        String owner = request.owner() != null ? request.owner() : permissionService.currentUser();
        String group = request.groupName() != null ? request.groupName() : "users";
        String checksum = checksumCalc.compute(content);

        quotaService.reserveAndCommit(owner, content.length);

        FileSystemNode node = FileSystemNode.builder()
                .name(PathUtils.fileName(request.path()))
                .absolutePath(request.path())
                .nodeType(NodeType.FILE)
                .parent(parent)
                .owner(owner)
                .groupName(group)
                .ownerBits((short) 6)  // rw-
                .groupBits((short) 4)  // r--
                .otherBits((short) 4)  // r--
                .sizeBytes(content.length)
                .checksum(checksum)
                .hidden(PathUtils.fileName(request.path()).startsWith("."))
                .build();

        node = nodeRepo.save(node);

        FileContent fileContent = FileContent.builder()
                .node(node)
                .content(content)
                .build();
        contentRepo.save(fileContent);

        if (!request.attributes().isEmpty()) {
            node.getAttributes().putAll(request.attributes());
            nodeRepo.save(node);
        }

        log.info("Created file: path={} size={} owner={}", request.path(), content.length, owner);
        return mapper.toNodeResponse(node, 0, false);
    }

    // ─── Read ─────────────────────────────────────────────────────────────────

    /**
     * Reads the full binary content of a file.
     *
     * @throws Exceptions.FileNotFoundException  if no file at path
     * @throws Exceptions.PermissionDeniedException if caller lacks READ
     */
    @Transactional(readOnly = true)
    public FileContentResponse readFile(String path) {
        PathUtils.validate(path);
        FileSystemNode node = resolveFile(path);
        permissionService.requireRead(node);

        FileContent fc = contentRepo.findByNodeId(node.getId())
                .orElseThrow(() -> new Exceptions.FileNotFoundException(path));

        // Defensive copy — never expose internal array
        byte[] copy = Arrays.copyOf(fc.getContent(), fc.getContent().length);
        node.touch();
        nodeRepo.save(node);

        return new FileContentResponse(
                path,
                Base64.getEncoder().encodeToString(copy),
                node.getChecksum(),
                node.getSizeBytes(),
                "base64"
        );
    }

    // ─── Write ────────────────────────────────────────────────────────────────

    /**
     * Overwrites the entire content of an existing file.
     * The previous content is saved as a new version entry before replacement.
     */
    @Transactional
    public NodeResponse writeFile(String path, WriteFileRequest request) {
        PathUtils.validate(path);
        FileSystemNode node = resolveFile(path);
        permissionService.requireWrite(node);
        lockService.assertNotLockedByOther(path, permissionService.currentUser());

        byte[] newContent = decodeBase64(request.contentBase64());
        long sizeDelta = newContent.length - node.getSizeBytes();

        if (sizeDelta > 0) {
            quotaService.reserveAndCommit(node.getOwner(), sizeDelta);
        }

        // Save current content as version before overwriting
        saveVersion(node, path);

        // Overwrite content
        FileContent fc = contentRepo.findByNodeId(node.getId())
                .orElseThrow(() -> new Exceptions.FileNotFoundException(path));
        fc.setContent(newContent);
        contentRepo.save(fc);

        // Update metadata
        String newChecksum = checksumCalc.compute(newContent);
        node.setSizeBytes(newContent.length);
        node.setChecksum(newChecksum);
        nodeRepo.save(node);

        if (sizeDelta < 0) {
            quotaService.release(node.getOwner(), Math.abs(sizeDelta));
        }

        int versionCount = (int) versionRepo.countByNodeId(node.getId());
        log.info("Wrote file: path={} newSize={}", path, newContent.length);
        return mapper.toNodeResponse(node, versionCount, lockService.isLocked(path));
    }

    // ─── Append ───────────────────────────────────────────────────────────────

    /**
     * Appends bytes to the end of an existing file.
     */
    @Transactional
    public NodeResponse appendFile(String path, String contentBase64) {
        PathUtils.validate(path);
        FileSystemNode node = resolveFile(path);
        permissionService.requireWrite(node);
        lockService.assertNotLockedByOther(path, permissionService.currentUser());

        byte[] extra = decodeBase64(contentBase64);
        quotaService.reserveAndCommit(node.getOwner(), extra.length);

        FileContent fc = contentRepo.findByNodeId(node.getId())
                .orElseThrow(() -> new Exceptions.FileNotFoundException(path));

        byte[] combined = new byte[fc.getContent().length + extra.length];
        System.arraycopy(fc.getContent(), 0, combined, 0, fc.getContent().length);
        System.arraycopy(extra, 0, combined, fc.getContent().length, extra.length);

        fc.setContent(combined);
        contentRepo.save(fc);

        node.setSizeBytes(combined.length);
        node.setChecksum(checksumCalc.compute(combined));
        nodeRepo.save(node);

        log.info("Appended to file: path={} appendedBytes={}", path, extra.length);
        return mapper.toNodeResponse(node, (int) versionRepo.countByNodeId(node.getId()),
                lockService.isLocked(path));
    }

    // ─── Delete ───────────────────────────────────────────────────────────────

    /**
     * Deletes a file. Soft delete moves it to a recoverable state; hard delete is permanent.
     *
     * @param hardDelete if {@code true}, content is removed permanently
     */
    @Transactional
    public void deleteFile(String path, boolean hardDelete) {
        PathUtils.validate(path);
        FileSystemNode node = resolveFile(path);
        FileSystemNode parent = resolveDirectory(PathUtils.parentPath(path));
        permissionService.requireWrite(parent);
        lockService.assertNotLockedByOther(path, permissionService.currentUser());

        if (hardDelete) {
            contentRepo.findByNodeId(node.getId()).ifPresent(contentRepo::delete);
            versionRepo.deleteAll(versionRepo.findByNodeIdOrderByVersionNumberDesc(node.getId()));
            quotaService.release(node.getOwner(), node.getSizeBytes());
            nodeRepo.delete(node);
            log.info("Hard-deleted file: path={}", path);
        } else {
            node.softDelete();
            nodeRepo.save(node);
            log.info("Soft-deleted file: path={}", path);
        }
    }

    // ─── Restore ──────────────────────────────────────────────────────────────

    /**
     * Restores a soft-deleted file to its original path.
     *
     * @throws Exceptions.FileNotFoundException      if not in trash
     * @throws Exceptions.PathAlreadyExistsException if something now exists at the original path
     */
    @Transactional
    public NodeResponse restoreFile(String path) {
        PathUtils.validate(path);
        FileSystemNode node = nodeRepo.findByAbsolutePathAndDeletedTrue(path)
                .orElseThrow(() -> new Exceptions.FileNotFoundException(path + " (not in trash)"));

        if (nodeRepo.existsByAbsolutePathAndDeletedFalse(path)) {
            throw new Exceptions.PathAlreadyExistsException(path);
        }

        quotaService.reserveAndCommit(node.getOwner(), node.getSizeBytes());

        node.setDeleted(false);
        node.setDeletedAt(null);
        nodeRepo.save(node);

        log.info("Restored file: path={}", path);
        return mapper.toNodeResponse(node, (int) versionRepo.countByNodeId(node.getId()), false);
    }

    // ─── Move ─────────────────────────────────────────────────────────────────

    /**
     * Moves a file to a new path. O(1) — no content copy.
     */
    @Transactional
    public NodeResponse moveFile(String srcPath, String dstPath) {
        PathUtils.validate(srcPath);
        PathUtils.validate(dstPath);

        FileSystemNode node = resolveFile(srcPath);
        FileSystemNode srcParent = resolveDirectory(PathUtils.parentPath(srcPath));
        FileSystemNode dstParent = resolveDirectory(PathUtils.parentPath(dstPath));

        permissionService.requireWrite(srcParent);
        permissionService.requireWrite(dstParent);
        lockService.assertNotLockedByOther(srcPath, permissionService.currentUser());

        if (nodeRepo.existsByAbsolutePathAndDeletedFalse(dstPath)) {
            throw new Exceptions.PathAlreadyExistsException(dstPath);
        }

        node.setName(PathUtils.fileName(dstPath));
        node.setAbsolutePath(dstPath);
        node.setParent(dstParent);
        nodeRepo.save(node);

        log.info("Moved file: {} → {}", srcPath, dstPath);
        return mapper.toNodeResponse(node, (int) versionRepo.countByNodeId(node.getId()),
                lockService.isLocked(dstPath));
    }

    // ─── Copy ─────────────────────────────────────────────────────────────────

    /**
     * Copies a file to a new path. O(n) — full content copy.
     */
    @Transactional
    public NodeResponse copyFile(String srcPath, String dstPath) {
        PathUtils.validate(srcPath);
        PathUtils.validate(dstPath);

        FileSystemNode src = resolveFile(srcPath);
        permissionService.requireRead(src);

        FileSystemNode dstParent = resolveDirectory(PathUtils.parentPath(dstPath));
        permissionService.requireWrite(dstParent);

        if (nodeRepo.existsByAbsolutePathAndDeletedFalse(dstPath)) {
            throw new Exceptions.PathAlreadyExistsException(dstPath);
        }

        FileContent srcContent = contentRepo.findByNodeId(src.getId())
                .orElseThrow(() -> new Exceptions.FileNotFoundException(srcPath));

        byte[] copiedBytes = Arrays.copyOf(srcContent.getContent(), srcContent.getContent().length);
        quotaService.reserveAndCommit(permissionService.currentUser(), copiedBytes.length);

        FileSystemNode copy = FileSystemNode.builder()
                .name(PathUtils.fileName(dstPath))
                .absolutePath(dstPath)
                .nodeType(NodeType.FILE)
                .parent(dstParent)
                .owner(permissionService.currentUser())
                .groupName(src.getGroupName())
                .ownerBits(src.getOwnerBits())
                .groupBits(src.getGroupBits())
                .otherBits(src.getOtherBits())
                .sizeBytes(src.getSizeBytes())
                .checksum(src.getChecksum())
                .hidden(src.isHidden())
                .build();

        copy = nodeRepo.save(copy);
        contentRepo.save(FileContent.builder().node(copy).content(copiedBytes).build());

        log.info("Copied file: {} → {}", srcPath, dstPath);
        return mapper.toNodeResponse(copy, 0, false);
    }

    // ─── Rename ───────────────────────────────────────────────────────────────

    /**
     * Renames a file within its current directory.
     */
    @Transactional
    public NodeResponse renameFile(String path, String newName) {
        PathUtils.validate(path);
        PathUtils.validateName(newName);

        FileSystemNode node = resolveFile(path);
        FileSystemNode parent = resolveDirectory(PathUtils.parentPath(path));
        permissionService.requireWrite(parent);
        lockService.assertNotLockedByOther(path, permissionService.currentUser());

        String newPath = PathUtils.join(PathUtils.parentPath(path), newName);
        if (nodeRepo.existsByAbsolutePathAndDeletedFalse(newPath)) {
            throw new Exceptions.PathAlreadyExistsException(newPath);
        }

        node.setName(newName);
        node.setAbsolutePath(newPath);
        node.setHidden(newName.startsWith("."));
        nodeRepo.save(node);

        return mapper.toNodeResponse(node, (int) versionRepo.countByNodeId(node.getId()),
                lockService.isLocked(newPath));
    }

    // ─── Version History ──────────────────────────────────────────────────────

    /**
     * Lists all stored versions of a file in descending order.
     */
    @Transactional(readOnly = true)
    public List<VersionResponse> listVersions(String path) {
        PathUtils.validate(path);
        FileSystemNode node = resolveFile(path);
        permissionService.requireRead(node);

        return versionRepo.findByNodeIdOrderByVersionNumberDesc(node.getId()).stream()
                .map(v -> new VersionResponse(v.getId(), v.getVersionNumber(),
                        v.getChecksum(), v.getSizeBytes(), v.getSavedAt(), v.getSavedBy()))
                .toList();
    }

    /**
     * Restores the file content to a specific version.
     */
    @Transactional
    public NodeResponse restoreVersion(String path, int versionNumber) {
        PathUtils.validate(path);
        FileSystemNode node = resolveFile(path);
        permissionService.requireWrite(node);

        FileVersion version = versionRepo.findByNodeIdAndVersionNumber(node.getId(), versionNumber)
                .orElseThrow(() -> new Exceptions.VersionNotFoundException(path, versionNumber));

        FileContent fc = contentRepo.findByNodeId(node.getId())
                .orElseThrow(() -> new Exceptions.FileNotFoundException(path));

        // Save current content as a new version before restoring
        saveVersion(node, path);

        fc.setContent(Arrays.copyOf(version.getContent(), version.getContent().length));
        contentRepo.save(fc);

        node.setSizeBytes(version.getSizeBytes());
        node.setChecksum(version.getChecksum());
        nodeRepo.save(node);

        return mapper.toNodeResponse(node, (int) versionRepo.countByNodeId(node.getId()),
                lockService.isLocked(path));
    }

    // ─── Stat ─────────────────────────────────────────────────────────────────

    /**
     * Returns metadata for a file without loading content.
     */
    @Transactional(readOnly = true)
    public NodeResponse statFile(String path) {
        PathUtils.validate(path);
        FileSystemNode node = resolveFile(path);
        permissionService.requireRead(node);

        return mapper.toNodeResponse(node, (int) versionRepo.countByNodeId(node.getId()),
                lockService.isLocked(path));
    }

    // ─── Private Helpers ──────────────────────────────────────────────────────

    private FileSystemNode resolveFile(String path) {
        FileSystemNode node = nodeRepo.findByAbsolutePathAndDeletedFalse(path)
                .orElseThrow(() -> new Exceptions.FileNotFoundException(path));
        if (node.getNodeType() != NodeType.FILE) {
            throw new Exceptions.NotAFileException(path);
        }
        return node;
    }

    private FileSystemNode resolveDirectory(String path) {
        if (PathUtils.ROOT.equals(path)) {
            return nodeRepo.findByAbsolutePathAndDeletedFalse(PathUtils.ROOT)
                    .orElseThrow(() -> new Exceptions.DirectoryNotFoundException(path));
        }
        FileSystemNode node = nodeRepo.findByAbsolutePathAndDeletedFalse(path)
                .orElseThrow(() -> new Exceptions.DirectoryNotFoundException(path));
        if (node.getNodeType() != NodeType.DIRECTORY) {
            throw new Exceptions.NotADirectoryException(path);
        }
        return node;
    }

    private void saveVersion(FileSystemNode node, String path) {
        contentRepo.findByNodeId(node.getId()).ifPresent(fc -> {
            long count = versionRepo.countByNodeId(node.getId());
            if (count >= props.getMaxVersionsPerFile()) {
                versionRepo.deleteOldestVersion(node.getId());
            }
            int nextVersion = versionRepo.findMaxVersionNumber(node.getId())
                    .map(v -> v + 1).orElse(1);

            FileVersion version = FileVersion.builder()
                    .node(node)
                    .versionNumber(nextVersion)
                    .content(Arrays.copyOf(fc.getContent(), fc.getContent().length))
                    .checksum(node.getChecksum())
                    .sizeBytes(node.getSizeBytes())
                    .savedBy(permissionService.currentUser())
                    .build();
            versionRepo.save(version);
        });
    }

    private byte[] decodeBase64(String base64) {
        if (base64 == null || base64.isBlank()) return new byte[0];
        try {
            byte[] decoded = Base64.getDecoder().decode(base64);
            if (decoded.length > props.getMaxFileSizeBytes()) {
                throw new Exceptions.ValidationException(
                        "File size " + decoded.length + " exceeds maximum " + props.getMaxFileSizeBytes());
            }
            return decoded;
        } catch (IllegalArgumentException e) {
            throw new Exceptions.ValidationException("contentBase64 is not valid Base64");
        }
    }
}
