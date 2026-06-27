package com.memfs.api.controller;

import com.memfs.api.dto.request.CreateDirectoryRequest;
import com.memfs.api.dto.request.MoveRequest;
import com.memfs.api.dto.response.NodeResponse;
import com.memfs.application.service.DirectoryService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * REST controller for all directory lifecycle operations.
 */
@RestController
@RequestMapping("/directories")
@RequiredArgsConstructor
public class DirectoryController {

    private final DirectoryService directoryService;

    @PostMapping
    public ResponseEntity<NodeResponse> createDirectory(
            @Valid @RequestBody CreateDirectoryRequest request) {
        NodeResponse result = request.createParents()
                ? directoryService.createDirectories(request.path())
                : directoryService.createDirectory(request.path());
        return ResponseEntity.status(HttpStatus.CREATED).body(result);
    }

    @GetMapping("/list")
    public ResponseEntity<List<NodeResponse>> listDirectory(
            @RequestParam String path,
            @RequestParam(defaultValue = "false") boolean includeHidden) {
        return ResponseEntity.ok(directoryService.listDirectory(path, includeHidden));
    }

    @GetMapping("/list/recursive")
    public ResponseEntity<List<NodeResponse>> listDirectoryRecursive(
            @RequestParam String path,
            @RequestParam(defaultValue = "false") boolean includeHidden) {
        return ResponseEntity.ok(directoryService.listDirectoryRecursive(path, includeHidden));
    }

    @GetMapping("/tree")
    public ResponseEntity<String> printTree(@RequestParam String path) {
        return ResponseEntity.ok(directoryService.printTree(path));
    }

    @DeleteMapping
    public ResponseEntity<Void> deleteDirectory(
            @RequestParam String path,
            @RequestParam(defaultValue = "false") boolean recursive) {
        if (recursive) {
            directoryService.deleteDirectoryRecursive(path);
        } else {
            directoryService.deleteDirectory(path);
        }
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/move")
    public ResponseEntity<NodeResponse> moveDirectory(
            @RequestParam String path,
            @Valid @RequestBody MoveRequest request) {
        return ResponseEntity.ok(directoryService.moveDirectory(path, request.destination()));
    }
}
