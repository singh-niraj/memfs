package com.memfs.api.controller;

import com.memfs.api.dto.response.NodeResponse;
import com.memfs.application.service.SearchService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * REST controller for filesystem search operations.
 * All search endpoints are read-only and require at least READ permission on the subtree root.
 */
@RestController
@RequestMapping("/search")
@RequiredArgsConstructor
public class SearchController {

    private final SearchService searchService;

    /**
     * Full search with optional combined criteria (AND logic).
     *
     * @param name      substring to match against file names (case-insensitive)
     * @param extension file extension without dot (e.g., {@code txt})
     * @param minBytes  minimum file size in bytes
     * @param maxBytes  maximum file size in bytes
     * @param owner     file owner username
     * @param rootPath  subtree to search within (default: root)
     */
    @GetMapping
    public ResponseEntity<List<NodeResponse>> search(
            @RequestParam(required = false) String name,
            @RequestParam(required = false) String extension,
            @RequestParam(required = false) Long minBytes,
            @RequestParam(required = false) Long maxBytes,
            @RequestParam(required = false) String owner,
            @RequestParam(defaultValue = "/") String rootPath) {
        return ResponseEntity.ok(
                searchService.search(name, extension, minBytes, maxBytes, owner, rootPath));
    }

    @GetMapping("/by-name")
    public ResponseEntity<List<NodeResponse>> findByName(
            @RequestParam String pattern,
            @RequestParam(defaultValue = "/") String rootPath) {
        return ResponseEntity.ok(searchService.findByName(pattern, rootPath));
    }

    @GetMapping("/by-extension")
    public ResponseEntity<List<NodeResponse>> findByExtension(
            @RequestParam String extension,
            @RequestParam(defaultValue = "/") String rootPath) {
        return ResponseEntity.ok(searchService.findByExtension(extension, rootPath));
    }

    @GetMapping("/by-size")
    public ResponseEntity<List<NodeResponse>> findBySizeRange(
            @RequestParam(defaultValue = "0") long minBytes,
            @RequestParam(defaultValue = "9223372036854775807") long maxBytes,
            @RequestParam(defaultValue = "/") String rootPath) {
        return ResponseEntity.ok(searchService.findBySizeRange(minBytes, maxBytes, rootPath));
    }

    @GetMapping("/by-owner")
    public ResponseEntity<List<NodeResponse>> findByOwner(
            @RequestParam String owner,
            @RequestParam(defaultValue = "/") String rootPath) {
        return ResponseEntity.ok(searchService.findByOwner(owner, rootPath));
    }
}
