package com.memfs.api.controller;

import com.memfs.api.dto.response.QuotaResponse;
import com.memfs.application.service.PermissionService;
import com.memfs.application.service.QuotaService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * REST controller for quota reporting and administration.
 */
@RestController
@RequestMapping("/quota")
@RequiredArgsConstructor
public class QuotaController {

    private final QuotaService quotaService;
    private final PermissionService permissionService;

    /** Returns the quota report for the currently authenticated user. */
    @GetMapping("/me")
    public ResponseEntity<QuotaResponse> myQuota() {
        return ResponseEntity.ok(quotaService.getReport(permissionService.currentUser()));
    }

    /** Returns the quota report for any user — admin only. */
    @GetMapping("/{identityId}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<QuotaResponse> getQuota(@PathVariable String identityId) {
        return ResponseEntity.ok(quotaService.getReport(identityId));
    }

    /** Sets the quota limit for a user — admin only. */
    @PutMapping("/{identityId}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> setQuota(
            @PathVariable String identityId,
            @RequestParam long limitBytes) {
        quotaService.setLimit(identityId, limitBytes);
        return ResponseEntity.noContent().build();
    }
}
