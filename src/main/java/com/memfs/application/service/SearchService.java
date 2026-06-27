package com.memfs.application.service;

import com.memfs.api.dto.response.NodeResponse;
import com.memfs.domain.entity.FileSystemNode;
import com.memfs.domain.repository.FileSystemNodeRepository;
import com.memfs.infrastructure.config.PathUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Provides search capabilities over the live filesystem using PostgreSQL queries.
 *
 * <p>All searches are read-only and operate on the live path index.
 * Results are filtered by {@code rootPath} prefix to support subtree searches.
 */
@Service
@RequiredArgsConstructor
public class SearchService {

    private final FileSystemNodeRepository nodeRepo;
    private final NodeResponseMapper mapper;

    /**
     * Finds files whose name matches an ILIKE pattern within a subtree.
     *
     * @param pattern  SQL ILIKE pattern (e.g., {@code %report%}, {@code *.log})
     * @param rootPath only return results under this path
     */
    @Transactional(readOnly = true)
    public List<NodeResponse> findByName(String pattern, String rootPath) {
        PathUtils.validate(rootPath);
        return nodeRepo.findByNamePattern(toLikePattern(pattern)).stream()
                .filter(n -> isUnder(n.getAbsolutePath(), rootPath))
                .map(n -> mapper.toNodeResponse(n, 0, false))
                .toList();
    }

    /**
     * Finds all live files with the given extension (case-insensitive).
     *
     * @param extension file extension without leading dot (e.g., {@code txt}, {@code log})
     * @param rootPath  subtree root
     */
    @Transactional(readOnly = true)
    public List<NodeResponse> findByExtension(String extension, String rootPath) {
        PathUtils.validate(rootPath);
        return nodeRepo.findByExtension(extension.toLowerCase()).stream()
                .filter(n -> isUnder(n.getAbsolutePath(), rootPath))
                .map(n -> mapper.toNodeResponse(n, 0, false))
                .toList();
    }

    /**
     * Finds all live files within the given size range (bytes, inclusive).
     *
     * @param minBytes minimum file size in bytes (0 to include empty files)
     * @param maxBytes maximum file size in bytes
     * @param rootPath subtree root
     */
    @Transactional(readOnly = true)
    public List<NodeResponse> findBySizeRange(long minBytes, long maxBytes, String rootPath) {
        PathUtils.validate(rootPath);
        return nodeRepo.findBySizeRange(minBytes, maxBytes).stream()
                .filter(n -> isUnder(n.getAbsolutePath(), rootPath))
                .map(n -> mapper.toNodeResponse(n, 0, false))
                .toList();
    }

    /**
     * Finds all live files owned by a specific user within a subtree.
     *
     * @param owner    owner username
     * @param rootPath subtree root
     */
    @Transactional(readOnly = true)
    public List<NodeResponse> findByOwner(String owner, String rootPath) {
        PathUtils.validate(rootPath);
        return nodeRepo.findByOwnerAndDeletedFalse(owner).stream()
                .filter(n -> isUnder(n.getAbsolutePath(), rootPath))
                .map(n -> mapper.toNodeResponse(n, 0, false))
                .toList();
    }

    /**
     * Full-tree search using all provided criteria combined with AND logic.
     * Any null/empty criterion is ignored.
     */
    @Transactional(readOnly = true)
    public List<NodeResponse> search(String namePattern, String extension,
                                     Long minBytes, Long maxBytes,
                                     String owner, String rootPath) {
        PathUtils.validate(rootPath);
        String prefix = PathUtils.ROOT.equals(rootPath) ? rootPath : rootPath + "/";

        return nodeRepo.findAllDescendants(prefix).stream()
                .filter(n -> namePattern == null || n.getName().toLowerCase()
                        .contains(namePattern.toLowerCase()))
                .filter(n -> extension == null || n.getExtension().equalsIgnoreCase(extension))
                .filter(n -> minBytes == null || n.getSizeBytes() >= minBytes)
                .filter(n -> maxBytes == null || n.getSizeBytes() <= maxBytes)
                .filter(n -> owner == null || n.getOwner().equals(owner))
                .map(n -> mapper.toNodeResponse(n, 0, false))
                .toList();
    }

    private boolean isUnder(String nodePath, String rootPath) {
        if (PathUtils.ROOT.equals(rootPath)) return true;
        return nodePath.startsWith(rootPath + "/") || nodePath.equals(rootPath);
    }

    private String toLikePattern(String input) {
        // Convert glob-style * to SQL % if needed
        return input.replace("*", "%");
    }
}
