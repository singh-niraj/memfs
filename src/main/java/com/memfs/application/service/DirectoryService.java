package com.memfs.application.service;

import com.memfs.api.dto.response.NodeResponse;
import com.memfs.domain.entity.FileSystemNode;
import com.memfs.domain.enums.NodeType;
import com.memfs.domain.repository.FileSystemNodeRepository;
import com.memfs.domain.repository.FileVersionRepository;
import com.memfs.infrastructure.config.PathUtils;
import com.memfs.infrastructure.exception.Exceptions;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Manages directory lifecycle — create, delete, list, move, tree-print.
 *
 * <p>Directory structural changes use Spring's {@code @Transactional} to ensure
 * atomicity. The adjacency-list model means a move only updates {@code parent_id}
 * and {@code absolute_path} — no full subtree copy is needed.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class DirectoryService {

    private final FileSystemNodeRepository nodeRepo;
    private final FileVersionRepository versionRepo;
    private final PermissionService permissionService;
    private final LockService lockService;
    private final NodeResponseMapper mapper;

    /**
     * Creates a single directory. Parent must exist.
     *
     * @throws Exceptions.DirectoryNotFoundException if parent does not exist
     * @throws Exceptions.PathAlreadyExistsException if directory already exists
     * @throws Exceptions.PermissionDeniedException  if caller lacks WRITE on parent
     */
    @Transactional
    public NodeResponse createDirectory(String path) {
        PathUtils.validate(path);
        PathUtils.validateName(PathUtils.fileName(path));

        String parentPath = PathUtils.parentPath(path);
        FileSystemNode parent = resolveDirectory(parentPath);
        permissionService.requireWrite(parent);

        if (nodeRepo.existsByAbsolutePathAndDeletedFalse(path)) {
            throw new Exceptions.PathAlreadyExistsException(path);
        }

        FileSystemNode dir = FileSystemNode.builder()
                .name(PathUtils.fileName(path))
                .absolutePath(path)
                .nodeType(NodeType.DIRECTORY)
                .parent(parent)
                .owner(permissionService.currentUser())
                .groupName("users")
                .ownerBits((short) 7)  // rwx
                .groupBits((short) 5)  // r-x
                .otherBits((short) 5)  // r-x
                .sizeBytes(0)
                .hidden(PathUtils.fileName(path).startsWith("."))
                .build();

        dir = nodeRepo.save(dir);
        log.info("Created directory: path={}", path);
        return mapper.toNodeResponse(dir, 0, false);
    }

    /**
     * Creates a directory and all missing ancestor directories (mkdir -p).
     */
    @Transactional
    public NodeResponse createDirectories(String path) {
        PathUtils.validate(path);
        ensurePathExists(path);
        FileSystemNode dir = nodeRepo.findByAbsolutePathAndDeletedFalse(path)
                .orElseThrow(() -> new Exceptions.DirectoryNotFoundException(path));
        return mapper.toNodeResponse(dir, 0, false);
    }

    /**
     * Deletes an empty directory.
     *
     * @throws Exceptions.DirectoryNotEmptyException if the directory has children
     */
    @Transactional
    public void deleteDirectory(String path) {
        PathUtils.validate(path);
        if (PathUtils.ROOT.equals(path)) {
            throw new Exceptions.PermissionDeniedException(path, "cannot delete root");
        }

        FileSystemNode dir = resolveDirectory(path);
        FileSystemNode parent = resolveDirectory(PathUtils.parentPath(path));
        permissionService.requireWrite(parent);

        List<FileSystemNode> children = nodeRepo.findByParentAndDeletedFalse(dir);
        if (!children.isEmpty()) {
            throw new Exceptions.DirectoryNotEmptyException(path);
        }

        nodeRepo.delete(dir);
        log.info("Deleted empty directory: path={}", path);
    }

    /**
     * Recursively deletes a directory and all its contents.
     * Files are hard-deleted; no trash for recursive operations.
     */
    @Transactional
    public void deleteDirectoryRecursive(String path) {
        PathUtils.validate(path);
        if (PathUtils.ROOT.equals(path)) {
            throw new Exceptions.PermissionDeniedException(path, "cannot delete root");
        }

        FileSystemNode dir = resolveDirectory(path);
        FileSystemNode parent = resolveDirectory(PathUtils.parentPath(path));
        permissionService.requireWrite(parent);

        // Post-order: delete descendants leaf-first
        deleteRecursive(dir);
        log.info("Recursively deleted directory: path={}", path);
    }

    /**
     * Lists the immediate children of a directory, sorted by name.
     *
     * @param includeHidden if false, hidden nodes (names starting with {@code .}) are excluded
     */
    @Transactional(readOnly = true)
    public List<NodeResponse> listDirectory(String path, boolean includeHidden) {
        PathUtils.validate(path);
        FileSystemNode dir = resolveDirectory(path);
        permissionService.requireExecute(dir);

        return nodeRepo.findByParentAndDeletedFalseOrderByName(dir).stream()
                .filter(n -> includeHidden || !n.isHidden())
                .map(n -> mapper.toNodeResponse(n,
                        n.getNodeType() == NodeType.FILE
                            ? (int) versionRepo.countByNodeId(n.getId()) : 0,
                        n.getNodeType() == NodeType.FILE && lockService.isLocked(n.getAbsolutePath())))
                .toList();
    }

    /**
     * Recursively lists all descendants of a directory.
     */
    @Transactional(readOnly = true)
    public List<NodeResponse> listDirectoryRecursive(String path, boolean includeHidden) {
        PathUtils.validate(path);
        FileSystemNode dir = resolveDirectory(path);
        permissionService.requireExecute(dir);

        String prefix = PathUtils.ROOT.equals(path) ? path : path + "/";
        return nodeRepo.findAllDescendants(prefix).stream()
                .filter(n -> includeHidden || !n.isHidden())
                .map(n -> mapper.toNodeResponse(n, 0, false))
                .toList();
    }

    /**
     * Renders a visual tree of the directory (like the {@code tree} command).
     */
    @Transactional(readOnly = true)
    public String printTree(String path) {
        PathUtils.validate(path);
        FileSystemNode dir = resolveDirectory(path);
        permissionService.requireExecute(dir);

        StringBuilder sb = new StringBuilder();
        sb.append(dir.getName()).append("\n");
        renderTree(dir, "", sb);
        return sb.toString();
    }

    /**
     * Moves a directory to a new parent path.
     * Updates absolute paths of the directory and all descendants in a single bulk query.
     */
    @Transactional
    public NodeResponse moveDirectory(String srcPath, String dstPath) {
        PathUtils.validate(srcPath);
        PathUtils.validate(dstPath);

        if (dstPath.startsWith(srcPath + "/")) {
            throw new Exceptions.InvalidPathException(dstPath,
                    "destination cannot be a descendant of source");
        }

        FileSystemNode dir = resolveDirectory(srcPath);
        FileSystemNode srcParent = resolveDirectory(PathUtils.parentPath(srcPath));
        FileSystemNode dstParent = resolveDirectory(PathUtils.parentPath(dstPath));

        permissionService.requireWrite(srcParent);
        permissionService.requireWrite(dstParent);

        if (nodeRepo.existsByAbsolutePathAndDeletedFalse(dstPath)) {
            throw new Exceptions.PathAlreadyExistsException(dstPath);
        }

        // Bulk update all descendant paths
        String oldPrefix = srcPath;
        String newPrefix = dstPath;
        nodeRepo.updatePathPrefix(oldPrefix + "/", newPrefix + "/");

        dir.setName(PathUtils.fileName(dstPath));
        dir.setAbsolutePath(dstPath);
        dir.setParent(dstParent);
        nodeRepo.save(dir);

        log.info("Moved directory: {} → {}", srcPath, dstPath);
        return mapper.toNodeResponse(dir, 0, false);
    }

    // ─── Private Helpers ──────────────────────────────────────────────────────

    private void ensurePathExists(String path) {
        if (PathUtils.ROOT.equals(path) || nodeRepo.existsByAbsolutePathAndDeletedFalse(path)) {
            return;
        }
        // Ensure parent exists first
        ensurePathExists(PathUtils.parentPath(path));

        if (!nodeRepo.existsByAbsolutePathAndDeletedFalse(path)) {
            createDirectory(path);
        }
    }

    private void deleteRecursive(FileSystemNode node) {
        List<FileSystemNode> children = nodeRepo.findByParentAndDeletedFalse(node);
        for (FileSystemNode child : children) {
            deleteRecursive(child);
        }
        nodeRepo.delete(node);
    }

    private void renderTree(FileSystemNode dir, String prefix, StringBuilder sb) {
        List<FileSystemNode> children = nodeRepo.findByParentAndDeletedFalseOrderByName(dir);
        for (int i = 0; i < children.size(); i++) {
            boolean last = (i == children.size() - 1);
            FileSystemNode child = children.get(i);
            sb.append(prefix).append(last ? "└── " : "├── ").append(child.getName());
            if (child.getNodeType() == NodeType.DIRECTORY) sb.append("/");
            sb.append("\n");
            if (child.getNodeType() == NodeType.DIRECTORY) {
                renderTree(child, prefix + (last ? "    " : "│   "), sb);
            }
        }
    }

    private FileSystemNode resolveDirectory(String path) {
        FileSystemNode node = nodeRepo.findByAbsolutePathAndDeletedFalse(path)
                .orElseThrow(() -> new Exceptions.DirectoryNotFoundException(path));
        if (node.getNodeType() != NodeType.DIRECTORY) {
            throw new Exceptions.NotADirectoryException(path);
        }
        return node;
    }
}
