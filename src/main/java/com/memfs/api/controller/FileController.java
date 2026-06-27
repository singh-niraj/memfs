package com.memfs.api.controller;

import com.memfs.api.dto.request.CreateFileRequest;
import com.memfs.api.dto.request.MoveRequest;
import com.memfs.api.dto.request.WriteFileRequest;
import com.memfs.api.dto.response.FileContentResponse;
import com.memfs.api.dto.response.NodeResponse;
import com.memfs.api.dto.response.VersionResponse;
import com.memfs.application.service.FileService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * REST controller exposing all file operations.
 *
 * <p>Path conventions:
 * <ul>
 *   <li>{@code POST   /files}              — create file</li>
 *   <li>{@code GET    /files/content}      — read file content (query param: path)</li>
 *   <li>{@code GET    /files/stat}         — file metadata (query param: path)</li>
 *   <li>{@code PUT    /files/content}      — write (overwrite) file</li>
 *   <li>{@code PATCH  /files/append}       — append to file</li>
 *   <li>{@code DELETE /files}              — delete file</li>
 *   <li>{@code POST   /files/restore}      — restore soft-deleted file</li>
 *   <li>{@code POST   /files/move}         — move file</li>
 *   <li>{@code POST   /files/copy}         — copy file</li>
 *   <li>{@code PATCH  /files/rename}       — rename file</li>
 *   <li>{@code GET    /files/versions}     — list versions</li>
 *   <li>{@code POST   /files/versions/{v}/restore} — restore version</li>
 * </ul>
 */
@RestController
@RequestMapping("/files")
@RequiredArgsConstructor
public class FileController {

    private final FileService fileService;

    @PostMapping
    public ResponseEntity<NodeResponse> createFile(@Valid @RequestBody CreateFileRequest request) {
        NodeResponse response = fileService.createFile(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/content")
    public ResponseEntity<FileContentResponse> readFile(@RequestParam String path) {
        return ResponseEntity.ok(fileService.readFile(path));
    }

    @GetMapping("/stat")
    public ResponseEntity<NodeResponse> statFile(@RequestParam String path) {
        return ResponseEntity.ok(fileService.statFile(path));
    }

    @PutMapping("/content")
    public ResponseEntity<NodeResponse> writeFile(
            @RequestParam String path,
            @Valid @RequestBody WriteFileRequest request) {
        return ResponseEntity.ok(fileService.writeFile(path, request));
    }

    @PatchMapping("/append")
    public ResponseEntity<NodeResponse> appendFile(
            @RequestParam String path,
            @RequestBody WriteFileRequest request) {
        return ResponseEntity.ok(fileService.appendFile(path, request.contentBase64()));
    }

    @DeleteMapping
    public ResponseEntity<Void> deleteFile(
            @RequestParam String path,
            @RequestParam(defaultValue = "false") boolean hard) {
        fileService.deleteFile(path, hard);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/restore")
    public ResponseEntity<NodeResponse> restoreFile(@RequestParam String path) {
        return ResponseEntity.ok(fileService.restoreFile(path));
    }

    @PostMapping("/move")
    public ResponseEntity<NodeResponse> moveFile(
            @RequestParam String path,
            @Valid @RequestBody MoveRequest request) {
        return ResponseEntity.ok(fileService.moveFile(path, request.destination()));
    }

    @PostMapping("/copy")
    public ResponseEntity<NodeResponse> copyFile(
            @RequestParam String path,
            @Valid @RequestBody MoveRequest request) {
        return ResponseEntity.ok(fileService.copyFile(path, request.destination()));
    }

    @PatchMapping("/rename")
    public ResponseEntity<NodeResponse> renameFile(
            @RequestParam String path,
            @RequestParam String newName) {
        return ResponseEntity.ok(fileService.renameFile(path, newName));
    }

    @GetMapping("/versions")
    public ResponseEntity<List<VersionResponse>> listVersions(@RequestParam String path) {
        return ResponseEntity.ok(fileService.listVersions(path));
    }

    @PostMapping("/versions/{versionNumber}/restore")
    public ResponseEntity<NodeResponse> restoreVersion(
            @RequestParam String path,
            @PathVariable int versionNumber) {
        return ResponseEntity.ok(fileService.restoreVersion(path, versionNumber));
    }
}
