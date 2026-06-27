package com.memfs.api.controller;

import com.memfs.api.dto.request.LockRequest;
import com.memfs.api.dto.response.LockResponse;
import com.memfs.application.service.LockService;
import com.memfs.application.service.PermissionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

/**
 * REST controller for file lock operations.
 */
@RestController
@RequestMapping("/locks")
@RequiredArgsConstructor
public class LockController {

    private final LockService lockService;
    private final PermissionService permissionService;

    @PostMapping
    public ResponseEntity<LockResponse> lockFile(
            @RequestParam String path,
            @Valid @RequestBody(required = false) LockRequest request) {
        Long ttl = (request != null) ? request.ttlSeconds() : null;
        LockResponse response = lockService.lock(path, permissionService.currentUser(), ttl);
        return ResponseEntity.ok(response);
    }

    @DeleteMapping("/{lockId}")
    public ResponseEntity<Void> unlockFile(
            @RequestParam String path,
            @PathVariable UUID lockId) {
        lockService.unlock(path, lockId, permissionService.currentUser());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/status")
    public ResponseEntity<Boolean> isLocked(@RequestParam String path) {
        return ResponseEntity.ok(lockService.isLocked(path));
    }
}
