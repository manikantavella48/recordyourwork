package com.recordyourwork.report.service;

import com.recordyourwork.common.BadRequestException;
import com.recordyourwork.report.dto.ProductivityReportResponse;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.springframework.stereotype.Service;

@Service
public class ReportExportService {

    public byte[] exportCsv(ProductivityReportResponse report) {
        StringBuilder sb = new StringBuilder();
        sb.append("Section,Label,PlannedHours,CompletedHours,ActualProductiveHours,CompletionPct\n");
        sb.append(csvRow("Summary", report.periodLabel(),
                report.plannedHours(), report.completedHours(), report.actualProductiveHours(),
                report.overallCompletionPercentage()));

        for (var cat : report.categoryBreakdown()) {
            sb.append(csvRow("Category", cat.categoryName(),
                    cat.plannedHours(), cat.completedHours(), cat.actualProductiveHours(),
                    cat.completionPercentage()));
        }
        for (var pt : report.trendPoints()) {
            sb.append(csvRow("Trend", pt.label(),
                    pt.plannedHours(), pt.completedHours(), pt.actualProductiveHours(),
                    pt.completionPercentage()));
        }
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    /**
     * Generates a genuine OOXML .xlsx workbook without external runtime dependencies.
     */
    public byte[] exportExcelXlsx(ProductivityReportResponse report) {
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream();
             ZipOutputStream zip = new ZipOutputStream(baos, StandardCharsets.UTF_8)) {

            writeZipEntry(zip, "[Content_Types].xml",
                    """
                    <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                    <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
                      <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
                      <Default Extension="xml" ContentType="application/xml"/>
                      <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
                      <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
                    </Types>
                    """);

            writeZipEntry(zip, "_rels/.rels",
                    """
                    <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                    <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                      <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
                    </Relationships>
                    """);

            writeZipEntry(zip, "xl/_rels/workbook.xml.rels",
                    """
                    <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                    <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                      <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
                    </Relationships>
                    """);

            writeZipEntry(zip, "xl/workbook.xml",
                    """
                    <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                    <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"
                              xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                      <sheets>
                        <sheet name="ProductivityReport" sheetId="1" r:id="rId1"/>
                      </sheets>
                    </workbook>
                    """);

            writeZipEntry(zip, "xl/worksheets/sheet1.xml", buildWorksheetXml(report));
            zip.finish();
            return baos.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to generate XLSX export", ex);
        }
    }

    /**
     * Generates a valid PDF 1.4 document with Helvetica typography and an accurate xref table.
     */
    public byte[] exportPdf(ProductivityReportResponse report) {
        List<String> lines = new ArrayList<>();
        lines.add("RecordYourWork - Productivity Report (" + report.period() + ")");
        lines.add("Period: " + report.periodLabel() + " (" + report.startDate() + " to " + report.endDate() + ")");
        lines.add("Timezone: " + report.timezone());
        lines.add("----------------------------------------------------------------------");
        lines.add(String.format(Locale.US,
                "Activities: %d | Completed: %d | Partial: %d | Pending: %d | Skipped: %d",
                report.totalActivities(), report.completedCount(), report.partiallyCompletedCount(),
                report.pendingCount(), report.skippedCount()));
        lines.add(String.format(Locale.US,
                "Hours -> Planned: %.2fh | Completed: %.2fh | Actual Productive: %.2fh | Completion: %.1f%%",
                report.plannedHours(), report.completedHours(), report.actualProductiveHours(),
                report.overallCompletionPercentage()));

        if (report.previousPeriodComparison() != null) {
            var cmp = report.previousPeriodComparison();
            lines.add(String.format(Locale.US,
                    "Previous (%s): %.1f%% (Delta: %+.1f%%, Completed Hours Delta: %+.2fh)",
                    cmp.previousLabel(), cmp.previousCompletionPercentage(),
                    cmp.completionDeltaPercentage(), cmp.completedHoursDelta()));
        }

        lines.add("----------------------------------------------------------------------");
        lines.add("Category Breakdown:");
        if (report.categoryBreakdown().isEmpty()) {
            lines.add("  No activities recorded in this period.");
        } else {
            for (var cat : report.categoryBreakdown()) {
                lines.add(String.format(Locale.US,
                        "  - %s: %d tasks | Planned %.2fh | Completed %.2fh | Productive %.2fh (%.1f%%)",
                        cat.categoryName(), cat.activityCount(), cat.plannedHours(),
                        cat.completedHours(), cat.actualProductiveHours(), cat.completionPercentage()));
            }
        }

        lines.add("----------------------------------------------------------------------");
        lines.add("Trend Breakdown:");
        for (int i = 0; i < Math.min(25, report.trendPoints().size()); i++) {
            var pt = report.trendPoints().get(i);
            lines.add(String.format(Locale.US,
                    "  %s: Planned %.2fh | Completed %.2fh | Productive %.2fh (%.1f%%)",
                    pt.label(), pt.plannedHours(), pt.completedHours(),
                    pt.actualProductiveHours(), pt.completionPercentage()));
        }

        return buildPdfBytes(lines);
    }

    public String resolveContentType(String format) {
        return switch (normalizeFormat(format)) {
            case "CSV" -> "text/csv; charset=utf-8";
            case "EXCEL", "XLSX" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
            case "PDF" -> "application/pdf";
            default -> throw new BadRequestException("Unsupported export format: " + format);
        };
    }

    public String resolveFileExtension(String format) {
        return switch (normalizeFormat(format)) {
            case "CSV" -> "csv";
            case "EXCEL", "XLSX" -> "xlsx";
            case "PDF" -> "pdf";
            default -> throw new BadRequestException("Unsupported export format: " + format);
        };
    }

    public byte[] export(ProductivityReportResponse report, String format) {
        return switch (normalizeFormat(format)) {
            case "CSV" -> exportCsv(report);
            case "EXCEL", "XLSX" -> exportExcelXlsx(report);
            case "PDF" -> exportPdf(report);
            default -> throw new BadRequestException("Unsupported export format: " + format);
        };
    }

    private String normalizeFormat(String format) {
        if (format == null || format.isBlank()) {
            return "CSV";
        }
        return format.trim().toUpperCase(Locale.ROOT);
    }

    private String csvRow(String section, String label, double planned, double completed, double productive, double pct) {
        return csvCell(section) + "," + csvCell(label) + ","
                + String.format(Locale.US, "%.2f,%.2f,%.2f,%.2f", planned, completed, productive, pct) + "\n";
    }

    private String csvCell(String val) {
        String safe = val == null ? "" : val.replace("\"", "\"\"");
        return "\"" + safe + "\"";
    }

    private String buildWorksheetXml(ProductivityReportResponse report) {
        List<List<Object>> rows = new ArrayList<>();
        rows.add(List.of("RecordYourWork Productivity Report", report.period().name(), report.periodLabel()));
        rows.add(List.of("Section", "Label", "PlannedHours", "CompletedHours", "ActualProductiveHours", "CompletionPct"));
        rows.add(List.of("Summary", report.periodLabel(),
                report.plannedHours(), report.completedHours(), report.actualProductiveHours(),
                report.overallCompletionPercentage()));

        for (var cat : report.categoryBreakdown()) {
            rows.add(List.of("Category", cat.categoryName(),
                    cat.plannedHours(), cat.completedHours(), cat.actualProductiveHours(),
                    cat.completionPercentage()));
        }
        for (var pt : report.trendPoints()) {
            rows.add(List.of("Trend", pt.label(),
                    pt.plannedHours(), pt.completedHours(), pt.actualProductiveHours(),
                    pt.completionPercentage()));
        }

        StringBuilder sb = new StringBuilder();
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>");
        sb.append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData>");
        for (int r = 0; r < rows.size(); r++) {
            int rowNum = r + 1;
            sb.append("<row r=\"").append(rowNum).append("\">");
            List<Object> cols = rows.get(r);
            for (int c = 0; c < cols.size(); c++) {
                String cellRef = String.valueOf((char) ('A' + c)) + rowNum;
                Object val = cols.get(c);
                if (val instanceof Number) {
                    sb.append("<c r=\"").append(cellRef).append("\"><v>").append(val).append("</v></c>");
                } else {
                    sb.append("<c r=\"").append(cellRef).append("\" t=\"inlineStr\"><is><t>")
                            .append(xmlEscape(String.valueOf(val)))
                            .append("</t></is></c>");
                }
            }
            sb.append("</row>");
        }
        sb.append("</sheetData></worksheet>");
        return sb.toString();
    }

    private String xmlEscape(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    private void writeZipEntry(ZipOutputStream zip, String name, String content) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(content.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    private byte[] buildPdfBytes(List<String> lines) {
        StringBuilder stream = new StringBuilder();
        stream.append("BT\n/F1 10 Tf\n48 760 Td\n14 TL\n");
        for (int i = 0; i < lines.size(); i++) {
            String escaped = escapePdfText(lines.get(i));
            if (i == 0) {
                stream.append("(").append(escaped).append(") Tj\n");
            } else {
                stream.append("T* (").append(escaped).append(") Tj\n");
            }
        }
        stream.append("ET\n");
        byte[] streamBytes = stream.toString().getBytes(StandardCharsets.US_ASCII);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        List<Integer> offsets = new ArrayList<>();
        writeAscii(out, "%PDF-1.4\n");

        offsets.add(out.size());
        writeAscii(out, "1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n");

        offsets.add(out.size());
        writeAscii(out, "2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n");

        offsets.add(out.size());
        writeAscii(out, "3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Resources << /Font << /F1 4 0 R >> >> /Contents 5 0 R >>\nendobj\n");

        offsets.add(out.size());
        writeAscii(out, "4 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>\nendobj\n");

        offsets.add(out.size());
        writeAscii(out, "5 0 obj\n<< /Length " + streamBytes.length + " >>\nstream\n");
        out.writeBytes(streamBytes);
        writeAscii(out, "endstream\nendobj\n");

        int xrefStart = out.size();
        writeAscii(out, "xref\n0 6\n0000000000 65535 f \n");
        for (int offset : offsets) {
            writeAscii(out, String.format(Locale.US, "%010d 00000 n \n", offset));
        }
        writeAscii(out, "trailer\n<< /Size 6 /Root 1 0 R >>\nstartxref\n" + xrefStart + "\n%%EOF\n");
        return out.toByteArray();
    }

    private String escapePdfText(String input) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < input.length(); i++) {
            char ch = input.charAt(i);
            if (ch == '\\' || ch == '(' || ch == ')') {
                sb.append('\\').append(ch);
            } else if (ch >= 32 && ch <= 126) {
                sb.append(ch);
            } else {
                sb.append(' ');
            }
        }
        return sb.toString();
    }

    private void writeAscii(ByteArrayOutputStream out, String text) {
        out.writeBytes(text.getBytes(StandardCharsets.US_ASCII));
    }
}
