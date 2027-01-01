package com.recordyourwork.report.controller;

import com.recordyourwork.report.dto.ProductivityReportResponse;
import com.recordyourwork.report.dto.ReportPeriod;
import com.recordyourwork.report.service.ReportExportService;
import com.recordyourwork.report.service.ReportService;
import com.recordyourwork.security.SecurityUtils;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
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

    public ReportController(ReportService reportService, ReportExportService reportExportService) {
        this.reportService = reportService;
        this.reportExportService = reportExportService;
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
        byte[] bytes = reportExportService.export(report, format);
        String ext = reportExportService.resolveFileExtension(format);
        String contentType = reportExportService.resolveContentType(format);
        String filename = "recordyourwork-" + parsed.name().toLowerCase() + "-" + report.startDate() + "." + ext;

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(MediaType.parseMediaType(contentType))
                .body(bytes);
    }
}
