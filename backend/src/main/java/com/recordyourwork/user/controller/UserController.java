package com.recordyourwork.user.controller;

import com.recordyourwork.security.SecurityUtils;
import com.recordyourwork.user.dto.UpdateProfileRequest;
import com.recordyourwork.user.dto.UserProfileResponse;
import com.recordyourwork.user.service.UserBackupService;
import com.recordyourwork.user.service.UserService;
import jakarta.validation.Valid;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/users")
public class UserController {

    private final UserService userService;
    private final UserBackupService userBackupService;

    public UserController(UserService userService, UserBackupService userBackupService) {
        this.userService = userService;
        this.userBackupService = userBackupService;
    }

    @GetMapping("/me")
    public ResponseEntity<UserProfileResponse> getMe() {
        return ResponseEntity.ok(userService.getProfile(SecurityUtils.getCurrentUserId()));
    }

    @PutMapping("/me")
    public ResponseEntity<UserProfileResponse> updateMe(@Valid @RequestBody UpdateProfileRequest request) {
        return ResponseEntity.ok(userService.updateProfile(SecurityUtils.getCurrentUserId(), request));
    }

    @GetMapping("/me/export")
    public ResponseEntity<Map<String, Object>> exportBackup() {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"recordyourwork-backup.json\"")
                .contentType(MediaType.APPLICATION_JSON)
                .body(userBackupService.exportUserBackup(SecurityUtils.getCurrentUserId()));
    }
}
