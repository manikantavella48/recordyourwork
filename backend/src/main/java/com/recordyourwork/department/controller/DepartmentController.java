package com.recordyourwork.department.controller;

import com.recordyourwork.department.dto.AssignHodRequest;
import com.recordyourwork.department.dto.DepartmentDto;
import com.recordyourwork.department.dto.DepartmentHodHistoryDto;
import com.recordyourwork.department.dto.DepartmentRequest;
import com.recordyourwork.department.service.DepartmentService;
import com.recordyourwork.security.SecurityUtils;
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
@RequestMapping("/api/departments")
public class DepartmentController {

    private final DepartmentService departmentService;

    public DepartmentController(DepartmentService departmentService) {
        this.departmentService = departmentService;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'PRINCIPAL', 'HOD')")
    public ResponseEntity<List<DepartmentDto>> listDepartments() {
        return ResponseEntity.ok(departmentService.listDepartments(SecurityUtils.getCurrentPrincipal()));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRINCIPAL', 'HOD')")
    public ResponseEntity<DepartmentDto> getDepartment(@PathVariable Long id) {
        return ResponseEntity.ok(departmentService.getDepartment(SecurityUtils.getCurrentPrincipal(), id));
    }

    @GetMapping("/{id}/history")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRINCIPAL', 'HOD')")
    public ResponseEntity<List<DepartmentHodHistoryDto>> getHodHistory(@PathVariable Long id) {
        return ResponseEntity.ok(departmentService.getHodHistory(SecurityUtils.getCurrentPrincipal(), id));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'PRINCIPAL')")
    public ResponseEntity<DepartmentDto> createDepartment(@Valid @RequestBody DepartmentRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(departmentService.createDepartment(SecurityUtils.getCurrentPrincipal(), request));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRINCIPAL')")
    public ResponseEntity<DepartmentDto> updateDepartment(
            @PathVariable Long id,
            @Valid @RequestBody DepartmentRequest request
    ) {
        return ResponseEntity.ok(departmentService.updateDepartment(SecurityUtils.getCurrentPrincipal(), id, request));
    }

    @PutMapping("/{id}/assign-hod")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRINCIPAL')")
    public ResponseEntity<DepartmentDto> assignHod(
            @PathVariable Long id,
            @RequestBody AssignHodRequest request
    ) {
        return ResponseEntity.ok(departmentService.assignHod(SecurityUtils.getCurrentPrincipal(), id, request));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRINCIPAL')")
    public ResponseEntity<Map<String, Object>> deleteDepartment(
            @PathVariable Long id,
            @RequestParam(required = false) Long reassignToDepartmentId,
            @RequestParam(required = false) String mode
    ) {
        return ResponseEntity.ok(departmentService.deleteOrArchiveDepartment(
                SecurityUtils.getCurrentPrincipal(), id, reassignToDepartmentId, mode));
    }
}
