package com.recordyourwork.user.controller;

import com.recordyourwork.common.PagedResponse;
import com.recordyourwork.department.dto.FacultyDepartmentHistoryDto;
import com.recordyourwork.security.SecurityUtils;
import com.recordyourwork.user.dto.CreateManagedUserRequest;
import com.recordyourwork.user.dto.ManagedUserDto;
import com.recordyourwork.user.dto.TransferDepartmentRequest;
import com.recordyourwork.user.dto.UpdateManagedUserRequest;
import com.recordyourwork.user.dto.UserAccountActionRequests;
import com.recordyourwork.user.service.UserManagementService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/users")
public class UserManagementController {

    private final UserManagementService userManagementService;

    public UserManagementController(UserManagementService userManagementService) {
        this.userManagementService = userManagementService;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'PRINCIPAL', 'HOD')")
    public ResponseEntity<PagedResponse<ManagedUserDto>> listUsers(
            @RequestParam(required = false) String role,
            @RequestParam(required = false) Long departmentId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size
    ) {
        return ResponseEntity.ok(userManagementService.listUsers(
                SecurityUtils.getCurrentPrincipal(), role, departmentId, status, q, page, size));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'PRINCIPAL', 'HOD')")
    public ResponseEntity<ManagedUserDto> createUser(@Valid @RequestBody CreateManagedUserRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(userManagementService.createUser(SecurityUtils.getCurrentPrincipal(), request));
    }

    @GetMapping("/{id:\\d+}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<ManagedUserDto> getUser(@PathVariable Long id) {
        return ResponseEntity.ok(userManagementService.getUser(SecurityUtils.getCurrentPrincipal(), id));
    }

    @GetMapping("/{id:\\d+}/department-history")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<List<FacultyDepartmentHistoryDto>> getDepartmentHistory(@PathVariable Long id) {
        return ResponseEntity.ok(userManagementService.getDepartmentHistory(SecurityUtils.getCurrentPrincipal(), id));
    }

    @PutMapping("/{id:\\d+}")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRINCIPAL', 'HOD')")
    public ResponseEntity<ManagedUserDto> updateUser(
            @PathVariable Long id,
            @Valid @RequestBody UpdateManagedUserRequest request
    ) {
        return ResponseEntity.ok(userManagementService.updateUser(SecurityUtils.getCurrentPrincipal(), id, request));
    }

    @DeleteMapping("/{id:\\d+}")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRINCIPAL', 'HOD')")
    public ResponseEntity<Map<String, Object>> deleteUser(@PathVariable Long id) {
        userManagementService.deleteUser(SecurityUtils.getCurrentPrincipal(), id);
        return ResponseEntity.ok(Map.of("deleted", true, "userId", id));
    }

    @PutMapping("/{id:\\d+}/department")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRINCIPAL')")
    public ResponseEntity<ManagedUserDto> transferDepartment(
            @PathVariable Long id,
            @Valid @RequestBody TransferDepartmentRequest request
    ) {
        return ResponseEntity.ok(userManagementService.transferDepartment(
                SecurityUtils.getCurrentPrincipal(), id, request));
    }

    @PutMapping("/{id:\\d+}/status")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRINCIPAL', 'HOD')")
    public ResponseEntity<ManagedUserDto> updateUserStatus(
            @PathVariable Long id,
            @Valid @RequestBody UserAccountActionRequests.StatusRequest request
    ) {
        return ResponseEntity.ok(userManagementService.updateUserStatus(
                SecurityUtils.getCurrentPrincipal(), id, request.status()));
    }

    @PostMapping("/{id:\\d+}/reset-password")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRINCIPAL', 'HOD')")
    public ResponseEntity<Map<String, Object>> resetPassword(
            @PathVariable Long id,
            @Valid @RequestBody UserAccountActionRequests.ResetPasswordRequest request
    ) {
        userManagementService.resetUserPassword(SecurityUtils.getCurrentPrincipal(), id, request.newPassword());
        return ResponseEntity.ok(Map.of("reset", true, "userId", id));
    }
}
