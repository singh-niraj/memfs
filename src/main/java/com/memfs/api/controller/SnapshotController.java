package com.memfs.api.controller;

import com.memfs.api.dto.request.SnapshotRequest;
import com.memfs.api.dto.response.SnapshotResponse;
import com.memfs.application.service.SnapshotService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * REST controller for filesystem snapshot operations.
 */
@RestController
@RequestMapping("/snapshots")
@RequiredArgsConstructor
public class SnapshotController {

    private final SnapshotService snapshotService;

    @PostMapping
    public ResponseEntity<SnapshotResponse> createSnapshot(
            @Valid @RequestBody SnapshotRequest request) {
        SnapshotResponse response = snapshotService.createSnapshot(
                request.name(), request.description());
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping
    public ResponseEntity<List<SnapshotResponse>> listSnapshots() {
        return ResponseEntity.ok(snapshotService.listSnapshots());
    }

    @GetMapping("/{name}")
    public ResponseEntity<SnapshotResponse> getSnapshot(@PathVariable String name) {
        return ResponseEntity.ok(snapshotService.getSnapshot(name));
    }

    @DeleteMapping("/{name}")
    public ResponseEntity<Void> deleteSnapshot(@PathVariable String name) {
        snapshotService.deleteSnapshot(name);
        return ResponseEntity.noContent().build();
    }
}
