package com.recordyourwork.sync.controller;

import com.recordyourwork.security.SecurityUtils;
import com.recordyourwork.sync.dto.SyncPullResponse;
import com.recordyourwork.sync.dto.SyncPushRequest;
import com.recordyourwork.sync.dto.SyncPushResponse;
import com.recordyourwork.sync.service.SyncService;
import jakarta.validation.Valid;
import java.time.Instant;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sync")
public class SyncController {

    private final SyncService syncService;

    public SyncController(SyncService syncService) {
        this.syncService = syncService;
    }

    @PostMapping("/push")
    public ResponseEntity<SyncPushResponse> push(@Valid @RequestBody SyncPushRequest request) {
        return ResponseEntity.ok(syncService.push(SecurityUtils.getCurrentUserId(), request));
    }

    @GetMapping("/pull")
    public ResponseEntity<SyncPullResponse> pull(
            @RequestParam(name = "since", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant since
    ) {
        return ResponseEntity.ok(syncService.pull(SecurityUtils.getCurrentUserId(), since));
    }
}
