package com.recordyourwork.report.controller;

import com.recordyourwork.common.PagedResponse;
import com.recordyourwork.report.dto.ErpReportDtos.DepartmentWorkHourReportResponse;
import com.recordyourwork.report.dto.ErpReportDtos.FacultyWorkHourReportResponse;
import com.recordyourwork.report.dto.ErpReportDtos.FacultyWorkHourSummaryDto;
import com.recordyourwork.report.dto.ErpReportDtos.InstitutionReportResponse;
import com.recordyourwork.report.dto.ProductivityReportResponse;
import com.recordyourwork.report.dto.ReportPeriod;
import com.recordyourwork.report.service.ReportExportService;
import com.recordyourwork.report.service.ReportService;
import com.recordyourwork.report.service.WorkHourReportService;
import com.recordyourwork.security.SecurityUtils;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/reports")
public class ReportController {

    private final ReportService reportService;
    private final ReportExportService reportExportService;
    private final WorkHourReportService workHourReportService;

    public ReportController(
            ReportService reportService,
            ReportExportService reportExportService,
            WorkHourReportService workHourReportService
    ) {
        this.reportService = reportService;
        this.reportExportService = reportExportService;
        this.workHourReportService = workHourReportService;
    }

    @GetMapping("/institution")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRINCIPAL')")
    public ResponseEntity<InstitutionReportResponse> getInstitutionReport(
            @RequestParam(defaultValue = "MONTHLY") String period,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate
    ) {
        ReportPeriod parsed = ReportPeriod.parse(period);
        return ResponseEntity.ok(workHourReportService.getInstitutionReport(
                SecurityUtils.getCurrentPrincipal(), parsed, date, startDate, endDate));
    }

    @GetMapping("/institution/export")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRINCIPAL')")
    public ResponseEntity<byte[]> exportInstitutionReport(
            @RequestParam(defaultValue = "MONTHLY") String period,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(defaultValue = "csv") String format
    ) {
        ReportPeriod parsed = ReportPeriod.parse(period);
        InstitutionReportResponse report = workHourReportService.getInstitutionReport(
                SecurityUtils.getCurrentPrincipal(), parsed, date, startDate, endDate);
        return buildExportResponse(
                workHourReportService.toExportableReport(report),
                "institution-" + parsed.name().toLowerCase(),
                report.startDate(),
                format
        );
    }

    @GetMapping("/department/{departmentId:\\d+}")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRINCIPAL', 'HOD')")
    public ResponseEntity<DepartmentWorkHourReportResponse> getDepartmentReport(
            @PathVariable Long departmentId,
            @RequestParam(defaultValue = "MONTHLY") String period,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate
    ) {
        ReportPeriod parsed = ReportPeriod.parse(period);
        return ResponseEntity.ok(workHourReportService.getDepartmentReport(
                SecurityUtils.getCurrentPrincipal(), departmentId, parsed, date, startDate, endDate));
    }

    @GetMapping("/department/{departmentId:\\d+}/export")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRINCIPAL', 'HOD')")
    public ResponseEntity<byte[]> exportDepartmentReport(
            @PathVariable Long departmentId,
            @RequestParam(defaultValue = "MONTHLY") String period,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(defaultValue = "csv") String format
    ) {
        ReportPeriod parsed = ReportPeriod.parse(period);
        DepartmentWorkHourReportResponse report = workHourReportService.getDepartmentReport(
                SecurityUtils.getCurrentPrincipal(), departmentId, parsed, date, startDate, endDate);
        return buildExportResponse(
                workHourReportService.toExportableReport(report),
                "department-" + report.departmentCode().toLowerCase() + "-" + parsed.name().toLowerCase(),
                report.startDate(),
                format
        );
    }

    @GetMapping("/department/{departmentId:\\d+}/faculty")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRINCIPAL', 'HOD')")
    public ResponseEntity<PagedResponse<FacultyWorkHourSummaryDto>> getDepartmentFaculty(
            @PathVariable Long departmentId,
            @RequestParam(defaultValue = "MONTHLY") String period,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size
    ) {
        ReportPeriod parsed = ReportPeriod.parse(period);
        return ResponseEntity.ok(workHourReportService.getDepartmentFacultySummary(
                SecurityUtils.getCurrentPrincipal(), departmentId, parsed, date, startDate, endDate, q, page, size));
    }

    @GetMapping("/faculty/{facultyId:\\d+}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<FacultyWorkHourReportResponse> getFacultyReport(
            @PathVariable Long facultyId,
            @RequestParam(defaultValue = "MONTHLY") String period,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate
    ) {
        ReportPeriod parsed = ReportPeriod.parse(period);
        return ResponseEntity.ok(workHourReportService.getFacultyReport(
                SecurityUtils.getCurrentPrincipal(), facultyId, parsed, date, startDate, endDate));
    }

    @GetMapping("/faculty/{facultyId:\\d+}/export")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<byte[]> exportFacultyReport(
            @PathVariable Long facultyId,
            @RequestParam(defaultValue = "MONTHLY") String period,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(defaultValue = "csv") String format
    ) {
        ReportPeriod parsed = ReportPeriod.parse(period);
        FacultyWorkHourReportResponse report = workHourReportService.getFacultyReport(
                SecurityUtils.getCurrentPrincipal(), facultyId, parsed, date, startDate, endDate);
        return buildExportResponse(
                workHourReportService.toExportableReport(report),
                "faculty-" + facultyId + "-" + parsed.name().toLowerCase(),
                report.startDate(),
                format
        );
    }

    @GetMapping("/my-work-hours")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<FacultyWorkHourReportResponse> getMyWorkHours(
            @RequestParam(defaultValue = "MONTHLY") String period,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate
    ) {
        ReportPeriod parsed = ReportPeriod.parse(period);
        return ResponseEntity.ok(workHourReportService.getFacultyReport(
                SecurityUtils.getCurrentPrincipal(), SecurityUtils.getCurrentUserId(), parsed, date, startDate, endDate));
    }

    @GetMapping("/my-work-hours/export")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<byte[]> exportMyWorkHours(
            @RequestParam(defaultValue = "MONTHLY") String period,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(defaultValue = "csv") String format
    ) {
        ReportPeriod parsed = ReportPeriod.parse(period);
        FacultyWorkHourReportResponse report = workHourReportService.getFacultyReport(
                SecurityUtils.getCurrentPrincipal(), SecurityUtils.getCurrentUserId(), parsed, date, startDate, endDate);
        return buildExportResponse(
                workHourReportService.toExportableReport(report),
                "my-work-hours-" + parsed.name().toLowerCase(),
                report.startDate(),
                format
        );
    }

    @GetMapping("/{period}")
    public ResponseEntity<ProductivityReportResponse> getReport(
            @PathVariable String period,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date
    ) {
        ReportPeriod parsed = ReportPeriod.parse(period);
        return ResponseEntity.ok(reportService.generateReport(SecurityUtils.getCurrentUserId(), parsed, date));
    }

    @GetMapping("/{period}/export")
    public ResponseEntity<byte[]> exportReport(
            @PathVariable String period,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(defaultValue = "csv") String format
    ) {
        ReportPeriod parsed = ReportPeriod.parse(period);
        ProductivityReportResponse report = reportService.generateReport(
                SecurityUtils.getCurrentUserId(), parsed, date);
        return buildExportResponse(report, "recordyourwork-" + parsed.name().toLowerCase(), report.startDate(), format);
    }

    private ResponseEntity<byte[]> buildExportResponse(
            ProductivityReportResponse report,
            String prefix,
            LocalDate startDate,
            String format
    ) {
        byte[] bytes = reportExportService.export(report, format);
        String ext = reportExportService.resolveFileExtension(format);
        String contentType = reportExportService.resolveContentType(format);
        String filename = prefix + "-" + startDate + "." + ext;

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(MediaType.parseMediaType(contentType))
                .body(bytes);
    }
}
