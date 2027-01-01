package com.recordyourwork.report.service;

import com.recordyourwork.common.BadRequestException;
import com.recordyourwork.report.dto.ProductivityReportResponse;
import com.recordyourwork.report.dto.ProductivityReportResponse.CategoryAllocationDto;
import com.recordyourwork.report.dto.ProductivityReportResponse.TrendPointDto;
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

    private static final String[] CHART_HEX_PALETTE = {
            "2563EB", "10B981", "8B5CF6", "F59E0B", "0EA5E9", "EC4899", "14B8A6", "6366F1"
    };

    public byte[] exportCsv(ProductivityReportResponse report) {
        StringBuilder sb = new StringBuilder();
        sb.append("RecordYourWork Productivity Report,").append(csvCell(report.period().name()))
                .append(",").append(csvCell(report.periodLabel()))
                .append(",").append(csvCell(report.startDate() + " to " + report.endDate()))
                .append(",").append(csvCell("Timezone: " + report.timezone())).append("\n");
        sb.append("Section,Label,ActivityCount,PlannedHours,CompletedHours,ActualProductiveHours,CompletionPct,SharePct,VisualGraph\n");

        sb.append(csvMetricsRow("Summary", report.periodLabel(), report.totalActivities(),
                report.plannedHours(), report.completedHours(), report.actualProductiveHours(),
                report.overallCompletionPercentage(), 100.0));

        if (report.previousPeriodComparison() != null) {
            var cmp = report.previousPeriodComparison();
            sb.append(csvMetricsRow("Comparison",
                    "Prev: " + cmp.previousLabel() + String.format(Locale.US, " (Delta %+.1f%%)", cmp.completionDeltaPercentage()),
                    0, cmp.previousPlannedHours(), cmp.previousCompletedHours(), cmp.previousCompletedHours(),
                    cmp.previousCompletionPercentage(), 0.0));
        }

        double totalPlanned = Math.max(0.01, report.plannedHours());
        appendStatusCsv(sb, "Completed", report.completedCount(), report.completedHours(), totalPlanned, 100.0);
        appendStatusCsv(sb, "Partially Completed", report.partiallyCompletedCount(), report.partiallyCompletedHours(), totalPlanned, 50.0);
        appendStatusCsv(sb, "Pending", report.pendingCount(), report.pendingHours(), totalPlanned, 0.0);
        appendStatusCsv(sb, "Skipped", report.skippedCount(), report.skippedHours(), totalPlanned, 0.0);

        for (var cat : report.categoryBreakdown()) {
            double sharePct = (cat.plannedHours() / totalPlanned) * 100.0;
            sb.append(csvMetricsRow("Category", cat.categoryName(), cat.activityCount(),
                    cat.plannedHours(), cat.completedHours(), cat.actualProductiveHours(),
                    cat.completionPercentage(), sharePct));
        }
        for (var pt : report.trendPoints()) {
            double sharePct = (pt.plannedHours() / totalPlanned) * 100.0;
            sb.append(csvMetricsRow("Trend", pt.label(), 0,
                    pt.plannedHours(), pt.completedHours(), pt.actualProductiveHours(),
                    pt.completionPercentage(), sharePct));
        }
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    /**
     * Generates a styled OOXML .xlsx workbook with embedded native Pie Chart and Column Graph.
     */
    public byte[] exportExcelXlsx(ProductivityReportResponse report) {
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream();
             ZipOutputStream zip = new ZipOutputStream(baos, StandardCharsets.UTF_8)) {

            SheetLayout layout = buildSheetAndRanges(report);

            writeZipEntry(zip, "[Content_Types].xml",
                    """
                    <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                    <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
                      <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
                      <Default Extension="xml" ContentType="application/xml"/>
                      <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
                      <Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
                      <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
                      <Override PartName="/xl/drawings/drawing1.xml" ContentType="application/vnd.openxmlformats-officedocument.drawing+xml"/>
                      <Override PartName="/xl/charts/chart1.xml" ContentType="application/vnd.openxmlformats-officedocument.drawingml.chart+xml"/>
                      <Override PartName="/xl/charts/chart2.xml" ContentType="application/vnd.openxmlformats-officedocument.drawingml.chart+xml"/>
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
                      <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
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

            writeZipEntry(zip, "xl/styles.xml", buildStylesXml());

            writeZipEntry(zip, "xl/worksheets/_rels/sheet1.xml.rels",
                    """
                    <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                    <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                      <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/drawing" Target="../drawings/drawing1.xml"/>
                    </Relationships>
                    """);

            writeZipEntry(zip, "xl/drawings/_rels/drawing1.xml.rels",
                    """
                    <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                    <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                      <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/chart" Target="../charts/chart1.xml"/>
                      <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/chart" Target="../charts/chart2.xml"/>
                    </Relationships>
                    """);

            writeZipEntry(zip, "xl/drawings/drawing1.xml", buildDrawingXml());
            writeZipEntry(zip, "xl/charts/chart1.xml", buildPieChartXml(layout));
            writeZipEntry(zip, "xl/charts/chart2.xml", buildBarChartXml(layout));
            writeZipEntry(zip, "xl/worksheets/sheet1.xml", layout.sheetXml());

            zip.finish();
            return baos.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to generate XLSX export", ex);
        }
    }

    /**
     * Generates a styled visual PDF 1.4 report with colored KPI cards, vector Pie Chart, Trend Bar/Line Graph, and tables.
     */
    public byte[] exportPdf(ProductivityReportResponse report) {
        StringBuilder cs = new StringBuilder();

        // Background canvas tint
        fillRect(cs, 0, 0, 612, 792, 0.976, 0.984, 1.0);

        // Top executive banner
        fillRect(cs, 0, 712, 612, 80, 0.118, 0.251, 0.686);
        fillRect(cs, 0, 708, 612, 4, 0.055, 0.647, 0.914);
        drawText(cs, "F2", 16, 36, 760, 1.0, 1.0, 1.0, "RecordYourWork - Productivity Analytics Report");
        drawText(cs, "F1", 9.5, 36, 740, 0.86, 0.92, 1.0,
                report.period().name() + " | " + report.periodLabel()
                        + " (" + report.startDate() + " to " + report.endDate() + ") | TZ: " + report.timezone());

        if (report.previousPeriodComparison() != null) {
            var cmp = report.previousPeriodComparison();
            String deltaText = String.format(Locale.US, "vs %s: %+.1f%% completion (%+.2fh)",
                    truncate(cmp.previousLabel(), 18), cmp.completionDeltaPercentage(), cmp.completedHoursDelta());
            drawText(cs, "F1", 8.5, 36, 722, 0.78, 0.93, 1.0, deltaText);
        }

        // 4 KPI Cards (y = 636..696)
        String[] kpiLabels = {"Planned Hours", "Completed Hours", "Actual Productive", "Completion Rate"};
        String[] kpiValues = {
                String.format(Locale.US, "%.2fh", report.plannedHours()),
                String.format(Locale.US, "%.2fh", report.completedHours()),
                String.format(Locale.US, "%.2fh", report.actualProductiveHours()),
                String.format(Locale.US, "%.1f%%", report.overallCompletionPercentage())
        };
        double[][] kpiColors = {
                {0.145, 0.388, 0.922},
                {0.063, 0.725, 0.506},
                {0.055, 0.647, 0.914},
                {0.486, 0.227, 0.929}
        };
        for (int i = 0; i < 4; i++) {
            double x = 36 + i * 138;
            fillStrokeRect(cs, x, 636, 126, 60, 1.0, 1.0, 1.0, 0.85, 0.89, 0.95);
            fillRect(cs, x, 692, 126, 4, kpiColors[i][0], kpiColors[i][1], kpiColors[i][2]);
            drawText(cs, "F1", 8.5, x + 10, 676, 0.35, 0.42, 0.52, kpiLabels[i]);
            drawText(cs, "F2", 15, x + 10, 650, kpiColors[i][0], kpiColors[i][1], kpiColors[i][2], kpiValues[i]);
        }

        // Status summary strip
        fillStrokeRect(cs, 36, 606, 540, 22, 0.937, 0.957, 1.0, 0.82, 0.87, 0.95);
        drawText(cs, "F2", 8.5, 46, 614, 0.16, 0.23, 0.35,
                String.format(Locale.US,
                        "Tasks: %d   |   Completed: %d (%.2fh)   |   Partial: %d (%.2fh)   |   Pending: %d (%.2fh)   |   Skipped: %d (%.2fh)",
                        report.totalActivities(),
                        report.completedCount(), report.completedHours(),
                        report.partiallyCompletedCount(), report.partiallyCompletedHours(),
                        report.pendingCount(), report.pendingHours(),
                        report.skippedCount(), report.skippedHours()));

        // Charts Row (y = 406..596)
        // Left: Pie Chart Card (x = 36..298)
        fillStrokeRect(cs, 36, 406, 262, 190, 1.0, 1.0, 1.0, 0.84, 0.89, 0.95);
        drawText(cs, "F2", 10.5, 48, 578, 0.118, 0.161, 0.231, "Time Allocation Pie Chart");
        drawPieChartToPdf(cs, report);

        // Right: Trend Bar/Line Chart Card (x = 310..576)
        fillStrokeRect(cs, 310, 406, 266, 190, 1.0, 1.0, 1.0, 0.84, 0.89, 0.95);
        drawText(cs, "F2", 10.5, 322, 578, 0.118, 0.161, 0.231, "Productivity Trend Graph");
        fillRect(cs, 472, 579, 8, 8, 0.231, 0.510, 0.965);
        drawText(cs, "F1", 7.5, 483, 580, 0.35, 0.42, 0.52, "Planned");
        fillRect(cs, 520, 579, 8, 8, 0.063, 0.725, 0.506);
        drawText(cs, "F1", 7.5, 531, 580, 0.35, 0.42, 0.52, "Productive");
        drawTrendChartToPdf(cs, report);

        // Data Tables Section (y = 48..394)
        double cursorY = 388;
        cursorY = drawCategoryTableToPdf(cs, report, cursorY);
        cursorY -= 12;
        if (cursorY > 96) {
            drawTrendTableToPdf(cs, report, cursorY);
        }

        // Footer bar
        fillRect(cs, 36, 36, 540, 1, 0.82, 0.86, 0.93);
        drawText(cs, "F1", 8, 36, 22, 0.40, 0.47, 0.56,
                "Generated by RecordYourWork Analytics | " + report.periodLabel() + " (" + report.startDate() + " to " + report.endDate() + ")");

        return buildPdfBytes(cs.toString());
    }

    private void drawPieChartToPdf(StringBuilder cs, ProductivityReportResponse report) {
        List<PieSlice> slices = buildPieSlices(report);
        double cx = 110;
        double cy = 486;
        double outerR = 54;
        double innerR = 24;

        double total = slices.stream().mapToDouble(PieSlice::value).sum();
        if (total <= 0.0) {
            drawFilledCircle(cs, cx, cy, outerR, 0.886, 0.910, 0.941);
            drawFilledCircle(cs, cx, cy, innerR, 1.0, 1.0, 1.0);
            drawText(cs, "F1", 8, 82, 483, 0.45, 0.52, 0.60, "No Data");
            return;
        }

        double currentDeg = 90.0; // Start at 12 o'clock clockwise
        for (PieSlice slice : slices) {
            double sweepDeg = (slice.value() / total) * 360.0;
            if (sweepDeg <= 0.1) continue;
            double endDeg = currentDeg - sweepDeg;
            double[] rgb = parseHexRgb(slice.colorHex());
            drawPieWedge(cs, cx, cy, outerR, currentDeg, endDeg, rgb[0], rgb[1], rgb[2]);
            currentDeg = endDeg;
        }

        // Donut cutout + center stat
        drawFilledCircle(cs, cx, cy, innerR, 1.0, 1.0, 1.0);
        drawText(cs, "F2", 9.5, cx - 15, cy + 2, 0.118, 0.161, 0.231,
                String.format(Locale.US, "%.1fh", total));
        drawText(cs, "F1", 7, cx - 14, cy - 10, 0.38, 0.45, 0.55,
                String.format(Locale.US, "%.0f%% done", report.overallCompletionPercentage()));

        // Legend on right side of card (up to 7 rows)
        double ly = 544;
        for (int i = 0; i < Math.min(7, slices.size()); i++) {
            PieSlice slice = slices.get(i);
            double[] rgb = parseHexRgb(slice.colorHex());
            double pct = (slice.value() / total) * 100.0;
            fillRect(cs, 174, ly - 1, 8, 8, rgb[0], rgb[1], rgb[2]);
            drawText(cs, "F1", 7.8, 186, ly, 0.18, 0.24, 0.34,
                    truncate(slice.label(), 13) + String.format(Locale.US, " (%.0f%%)", pct));
            ly -= 17;
        }
    }

    private void drawTrendChartToPdf(StringBuilder cs, ProductivityReportResponse report) {
        List<TrendPointDto> raw = report.trendPoints();
        if (raw == null || raw.isEmpty()) {
            drawText(cs, "F1", 8.5, 410, 492, 0.45, 0.52, 0.60, "No trend points in period.");
            return;
        }
        List<TrendPointDto> pts = raw.size() > 10 ? sampleTrends(raw, 10) : raw;
        double maxH = 1.0;
        for (TrendPointDto p : pts) {
            maxH = Math.max(maxH, Math.max(p.plannedHours(), p.actualProductiveHours()));
        }

        double plotX = 344;
        double plotY = 434;
        double plotW = 220;
        double plotH = 122;

        // Horizontal gridlines & Y ticks
        for (int g = 0; g <= 4; g++) {
            double ratio = g / 4.0;
            double gy = plotY + plotH * ratio;
            cs.append(String.format(Locale.US, "0.88 0.91 0.95 RG 0.6 w %.2f %.2f m %.2f %.2f l S\n",
                    plotX, gy, plotX + plotW, gy));
            drawText(cs, "F1", 7, plotX - 28, gy - 2, 0.45, 0.52, 0.60,
                    String.format(Locale.US, "%.1fh", maxH * ratio));
        }

        double slotW = plotW / pts.size();
        double barW = Math.max(4.0, Math.min(11.0, slotW * 0.34));
        List<double[]> linePts = new ArrayList<>();

        for (int i = 0; i < pts.size(); i++) {
            TrendPointDto p = pts.get(i);
            double cx = plotX + slotW * (i + 0.5);
            double hPlan = (p.plannedHours() / maxH) * plotH;
            double hProd = (p.actualProductiveHours() / maxH) * plotH;

            if (hPlan > 0.3) {
                fillRect(cs, cx - barW - 0.8, plotY, barW, hPlan, 0.231, 0.510, 0.965);
            }
            if (hProd > 0.3) {
                fillRect(cs, cx + 0.8, plotY, barW, hProd, 0.063, 0.725, 0.506);
            }
            linePts.add(new double[]{cx, plotY + hProd});

            String shortLbl = p.label().length() > 6 ? p.label().substring(p.label().length() - 5) : p.label();
            drawText(cs, "F1", 6.5, cx - 10, plotY - 12, 0.38, 0.45, 0.55, shortLbl);
        }

        // Productive trend polyline overlay
        if (linePts.size() > 1) {
            cs.append("0.024 0.588 0.412 RG 1.4 w ");
            for (int i = 0; i < linePts.size(); i++) {
                double[] pt = linePts.get(i);
                cs.append(String.format(Locale.US, "%.2f %.2f %s ", pt[0], pt[1], i == 0 ? "m" : "l"));
            }
            cs.append("S\n");
        }
        for (double[] pt : linePts) {
            drawFilledCircle(cs, pt[0], pt[1], 2.2, 0.024, 0.588, 0.412);
        }
    }

    private double drawCategoryTableToPdf(StringBuilder cs, ProductivityReportResponse report, double topY) {
        fillStrokeRect(cs, 36, topY - 18, 540, 20, 0.145, 0.388, 0.922, 0.145, 0.388, 0.922);
        drawText(cs, "F2", 9, 44, topY - 11, 1.0, 1.0, 1.0, "Category Breakdown");
        drawText(cs, "F2", 8.5, 225, topY - 11, 1.0, 1.0, 1.0, "Tasks");
        drawText(cs, "F2", 8.5, 285, topY - 11, 1.0, 1.0, 1.0, "Planned");
        drawText(cs, "F2", 8.5, 360, topY - 11, 1.0, 1.0, 1.0, "Completed");
        drawText(cs, "F2", 8.5, 442, topY - 11, 1.0, 1.0, 1.0, "Productive");
        drawText(cs, "F2", 8.5, 522, topY - 11, 1.0, 1.0, 1.0, "Done %");

        double y = topY - 18;
        List<CategoryAllocationDto> cats = report.categoryBreakdown();
        if (cats == null || cats.isEmpty()) {
            y -= 18;
            fillStrokeRect(cs, 36, y, 540, 18, 1.0, 1.0, 1.0, 0.86, 0.90, 0.95);
            drawText(cs, "F1", 8.5, 44, y + 5, 0.45, 0.52, 0.60, "No category activity records for this period.");
            return y;
        }

        int limit = Math.min(6, cats.size());
        for (int i = 0; i < limit; i++) {
            var cat = cats.get(i);
            y -= 18;
            double bg = (i % 2 == 0) ? 1.0 : 0.965;
            fillStrokeRect(cs, 36, y, 540, 18, bg, bg == 1.0 ? 1.0 : 0.976, 1.0, 0.86, 0.90, 0.95);
            double[] rgb = parseHexRgb(cat.colorCode() != null ? cat.colorCode() : "#" + CHART_HEX_PALETTE[i % CHART_HEX_PALETTE.length]);
            fillRect(cs, 44, y + 5, 7, 7, rgb[0], rgb[1], rgb[2]);
            drawText(cs, "F1", 8.5, 56, y + 5, 0.14, 0.20, 0.30, truncate(cat.categoryName(), 24));
            drawText(cs, "F1", 8.5, 232, y + 5, 0.14, 0.20, 0.30, String.valueOf(cat.activityCount()));
            drawText(cs, "F1", 8.5, 285, y + 5, 0.14, 0.20, 0.30, String.format(Locale.US, "%.2fh", cat.plannedHours()));
            drawText(cs, "F1", 8.5, 360, y + 5, 0.14, 0.20, 0.30, String.format(Locale.US, "%.2fh", cat.completedHours()));
            drawText(cs, "F1", 8.5, 442, y + 5, 0.14, 0.20, 0.30, String.format(Locale.US, "%.2fh", cat.actualProductiveHours()));
            drawText(cs, "F2", 8.5, 522, y + 5, rgb[0], rgb[1], rgb[2], String.format(Locale.US, "%.1f%%", cat.completionPercentage()));
        }
        return y;
    }

    private void drawTrendTableToPdf(StringBuilder cs, ProductivityReportResponse report, double topY) {
        fillStrokeRect(cs, 36, topY - 18, 540, 20, 0.243, 0.275, 0.690, 0.243, 0.275, 0.690);
        drawText(cs, "F2", 9, 44, topY - 11, 1.0, 1.0, 1.0, "Trend Interval");
        drawText(cs, "F2", 8.5, 240, topY - 11, 1.0, 1.0, 1.0, "Planned");
        drawText(cs, "F2", 8.5, 330, topY - 11, 1.0, 1.0, 1.0, "Completed");
        drawText(cs, "F2", 8.5, 425, topY - 11, 1.0, 1.0, 1.0, "Productive");
        drawText(cs, "F2", 8.5, 515, topY - 11, 1.0, 1.0, 1.0, "Completion");

        List<TrendPointDto> pts = report.trendPoints().size() > 8 ? sampleTrends(report.trendPoints(), 8) : report.trendPoints();
        double y = topY - 18;
        for (int i = 0; i < pts.size() && y > 62; i++) {
            var pt = pts.get(i);
            y -= 17;
            double bg = (i % 2 == 0) ? 1.0 : 0.965;
            fillStrokeRect(cs, 36, y, 540, 17, bg, bg == 1.0 ? 1.0 : 0.976, 1.0, 0.86, 0.90, 0.95);
            drawText(cs, "F1", 8, 44, y + 5, 0.14, 0.20, 0.30, truncate(pt.label(), 28));
            drawText(cs, "F1", 8, 240, y + 5, 0.14, 0.20, 0.30, String.format(Locale.US, "%.2fh", pt.plannedHours()));
            drawText(cs, "F1", 8, 330, y + 5, 0.14, 0.20, 0.30, String.format(Locale.US, "%.2fh", pt.completedHours()));
            drawText(cs, "F1", 8, 425, y + 5, 0.14, 0.20, 0.30, String.format(Locale.US, "%.2fh", pt.actualProductiveHours()));
            drawText(cs, "F1", 8, 515, y + 5, 0.06, 0.55, 0.38, String.format(Locale.US, "%.1f%%", pt.completionPercentage()));
        }
    }

    private void drawPieWedge(StringBuilder cs, double cx, double cy, double r, double startDeg, double endDeg,
                              double red, double green, double blue) {
        double span = startDeg - endDeg;
        int steps = Math.max(1, (int) Math.ceil(Math.abs(span) / 45.0));
        double stepDeg = span / steps;

        cs.append(String.format(Locale.US, "%.3f %.3f %.3f rg 1.0 1.0 1.0 RG 1.4 w\n", red, green, blue));
        double a0 = Math.toRadians(startDeg);
        double x0 = cx + r * Math.cos(a0);
        double y0 = cy + r * Math.sin(a0);
        cs.append(String.format(Locale.US, "%.2f %.2f m %.2f %.2f l\n", cx, cy, x0, y0));

        for (int s = 0; s < steps; s++) {
            double deg1 = startDeg - s * stepDeg;
            double deg2 = deg1 - stepDeg;
            double r1 = Math.toRadians(deg1);
            double r2 = Math.toRadians(deg2);
            double dTheta = r2 - r1;
            double k = (4.0 / 3.0) * Math.tan(dTheta / 4.0);

            double xStart = cx + r * Math.cos(r1);
            double yStart = cy + r * Math.sin(r1);
            double xEnd = cx + r * Math.cos(r2);
            double yEnd = cy + r * Math.sin(r2);

            double c1x = xStart - k * r * Math.sin(r1);
            double c1y = yStart + k * r * Math.cos(r1);
            double c2x = xEnd + k * r * Math.sin(r2);
            double c2y = yEnd - k * r * Math.cos(r2);

            cs.append(String.format(Locale.US, "%.2f %.2f %.2f %.2f %.2f %.2f c\n", c1x, c1y, c2x, c2y, xEnd, yEnd));
        }
        cs.append("h B\n");
    }

    private void drawFilledCircle(StringBuilder cs, double cx, double cy, double r, double red, double green, double blue) {
        double k = 0.5522847498;
        cs.append(String.format(Locale.US, "%.3f %.3f %.3f rg\n", red, green, blue));
        cs.append(String.format(Locale.US, "%.2f %.2f m\n", cx + r, cy));
        cs.append(String.format(Locale.US, "%.2f %.2f %.2f %.2f %.2f %.2f c\n", cx + r, cy + k * r, cx + k * r, cy + r, cx, cy + r));
        cs.append(String.format(Locale.US, "%.2f %.2f %.2f %.2f %.2f %.2f c\n", cx - k * r, cy + r, cx - r, cy + k * r, cx - r, cy));
        cs.append(String.format(Locale.US, "%.2f %.2f %.2f %.2f %.2f %.2f c\n", cx - r, cy - k * r, cx - k * r, cy - r, cx, cy - r));
        cs.append(String.format(Locale.US, "%.2f %.2f %.2f %.2f %.2f %.2f c f\n", cx + k * r, cy - r, cx + r, cy - k * r, cx + r, cy));
    }

    private void fillRect(StringBuilder cs, double x, double y, double w, double h, double r, double g, double b) {
        cs.append(String.format(Locale.US, "%.3f %.3f %.3f rg %.2f %.2f %.2f %.2f re f\n", r, g, b, x, y, w, h));
    }

    private void fillStrokeRect(StringBuilder cs, double x, double y, double w, double h,
                                double fr, double fg, double fb, double sr, double sg, double sb) {
        cs.append(String.format(Locale.US, "%.3f %.3f %.3f rg %.3f %.3f %.3f RG 0.8 w %.2f %.2f %.2f %.2f re B\n",
                fr, fg, fb, sr, sg, sb, x, y, w, h));
    }

    private void drawText(StringBuilder cs, String fontAlias, double size, double x, double y,
                          double r, double g, double b, String text) {
        cs.append(String.format(Locale.US, "BT /%s %.1f Tf %.3f %.3f %.3f rg 1 0 0 1 %.2f %.2f Tm (%s) Tj ET\n",
                fontAlias, size, r, g, b, x, y, escapePdfText(text)));
    }

    private List<PieSlice> buildPieSlices(ProductivityReportResponse report) {
        List<PieSlice> slices = new ArrayList<>();
        if (report.categoryBreakdown() != null) {
            int i = 0;
            for (var cat : report.categoryBreakdown()) {
                double val = cat.plannedHours() > 0 ? cat.plannedHours() : cat.activityCount();
                if (val > 0) {
                    String hex = cat.colorCode() != null && !cat.colorCode().isBlank()
                            ? cat.colorCode() : "#" + CHART_HEX_PALETTE[i % CHART_HEX_PALETTE.length];
                    slices.add(new PieSlice(cat.categoryName(), val, hex));
                    i++;
                }
            }
        }
        if (slices.isEmpty()) {
            if (report.completedHours() > 0) slices.add(new PieSlice("Completed", report.completedHours(), "#10B981"));
            if (report.partiallyCompletedHours() > 0) slices.add(new PieSlice("Partial", report.partiallyCompletedHours(), "#F59E0B"));
            if (report.pendingHours() > 0) slices.add(new PieSlice("Pending", report.pendingHours(), "#3B82F6"));
            if (report.skippedHours() > 0) slices.add(new PieSlice("Skipped", report.skippedHours(), "#EF4444"));
        }
        return slices;
    }

    private double[] parseHexRgb(String hex) {
        String clean = hex == null ? "2563EB" : hex.replace("#", "").trim();
        if (clean.length() != 6) {
            return new double[]{0.145, 0.388, 0.922};
        }
        try {
            int r = Integer.parseInt(clean.substring(0, 2), 16);
            int g = Integer.parseInt(clean.substring(2, 4), 16);
            int b = Integer.parseInt(clean.substring(4, 6), 16);
            return new double[]{r / 255.0, g / 255.0, b / 255.0};
        } catch (NumberFormatException e) {
            return new double[]{0.145, 0.388, 0.922};
        }
    }

    private List<TrendPointDto> sampleTrends(List<TrendPointDto> raw, int maxBuckets) {
        int step = (int) Math.ceil((double) raw.size() / maxBuckets);
        List<TrendPointDto> out = new ArrayList<>();
        for (int i = 0; i < raw.size(); i += step) {
            int end = Math.min(raw.size(), i + step);
            List<TrendPointDto> chunk = raw.subList(i, end);
            double planned = chunk.stream().mapToDouble(TrendPointDto::plannedHours).sum();
            double completed = chunk.stream().mapToDouble(TrendPointDto::completedHours).sum();
            double productive = chunk.stream().mapToDouble(TrendPointDto::actualProductiveHours).sum();
            double pct = planned > 0 ? Math.min(100.0, (productive / planned) * 100.0) : 0.0;
            String label = chunk.size() == 1 ? chunk.get(0).label()
                    : shortEdge(chunk.get(0).label()) + "-" + shortEdge(chunk.get(chunk.size() - 1).label());
            out.add(new TrendPointDto(label, chunk.get(0).startDate(), chunk.get(chunk.size() - 1).endDate(),
                    planned, completed, productive, pct));
        }
        return out;
    }

    private String shortEdge(String label) {
        return label.length() > 5 ? label.substring(label.length() - 5) : label;
    }

    private String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max - 2) + "..";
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

    private void appendStatusCsv(StringBuilder sb, String label, int count, double hours, double totalPlanned, double pct) {
        double share = (hours / totalPlanned) * 100.0;
        sb.append(csvMetricsRow("Status", label, count, hours, "Completed".equals(label) ? hours : 0.0,
                "Completed".equals(label) ? hours : ("Partially Completed".equals(label) ? hours * 0.5 : 0.0), pct, share));
    }

    private String csvMetricsRow(String section, String label, int count, double planned, double completed,
                                 double productive, double pct, double sharePct) {
        return csvCell(section) + "," + csvCell(label) + "," + count + ","
                + String.format(Locale.US, "%.2f,%.2f,%.2f,%.2f,%.2f", planned, completed, productive, pct, sharePct)
                + "," + csvCell(asciiBar(pct)) + "\n";
    }

    private String asciiBar(double pct) {
        int filled = (int) Math.round(Math.min(100.0, Math.max(0.0, pct)) / 10.0);
        return "#".repeat(filled) + "-".repeat(10 - filled) + String.format(Locale.US, " %.0f%%", pct);
    }

    private String csvCell(String val) {
        String safe = val == null ? "" : val.replace("\"", "\"\"");
        return "\"" + safe + "\"";
    }

    private SheetLayout buildSheetAndRanges(ProductivityReportResponse report) {
        List<RowSpec> rows = new ArrayList<>();
        List<String> merges = new ArrayList<>();

        // Row 1: Title banner
        rows.add(new RowSpec(1, 28, List.of(
                CellSpec.str(0, "RecordYourWork - Executive Productivity Report", 1),
                CellSpec.str(1, "", 1), CellSpec.str(2, "", 1), CellSpec.str(3, "", 1),
                CellSpec.str(4, "", 1), CellSpec.str(5, "", 1), CellSpec.str(6, "", 1))));
        merges.add("A1:G1");

        // Row 2: Subtitle
        String subtitle = report.period().name() + " | " + report.periodLabel()
                + " (" + report.startDate() + " to " + report.endDate() + ") | Timezone: " + report.timezone();
        rows.add(new RowSpec(2, 20, List.of(
                CellSpec.str(0, subtitle, 2),
                CellSpec.str(1, "", 2), CellSpec.str(2, "", 2), CellSpec.str(3, "", 2),
                CellSpec.str(4, "", 2), CellSpec.str(5, "", 2), CellSpec.str(6, "", 2))));
        merges.add("A2:G2");

        // Row 4-5: Executive KPIs
        rows.add(new RowSpec(4, 19, List.of(
                CellSpec.str(0, "Planned Hours", 4),
                CellSpec.str(1, "Completed Hours", 4),
                CellSpec.str(2, "Productive Hours", 4),
                CellSpec.str(3, "Completion Rate", 4),
                CellSpec.str(4, "Total Tasks", 4),
                CellSpec.str(5, "Completed Tasks", 4),
                CellSpec.str(6, "Delta vs Previous", 4))));
        double deltaPct = report.previousPeriodComparison() != null
                ? report.previousPeriodComparison().completionDeltaPercentage() / 100.0 : 0.0;
        rows.add(new RowSpec(5, 22, List.of(
                CellSpec.num(0, report.plannedHours(), 5),
                CellSpec.num(1, report.completedHours(), 5),
                CellSpec.num(2, report.actualProductiveHours(), 5),
                CellSpec.num(3, report.overallCompletionPercentage() / 100.0, 7),
                CellSpec.num(4, report.totalActivities(), 12),
                CellSpec.num(5, report.completedCount(), 12),
                CellSpec.num(6, deltaPct, 7))));

        // Row 7..12: Status Breakdown (rows 9..12 data)
        rows.add(new RowSpec(7, 20, List.of(
                CellSpec.str(0, "Activity Status Breakdown", 11),
                CellSpec.str(1, "", 11), CellSpec.str(2, "", 11), CellSpec.str(3, "", 11),
                CellSpec.str(4, "", 11), CellSpec.str(5, "", 11), CellSpec.str(6, "", 11))));
        merges.add("A7:G7");
        rows.add(new RowSpec(8, 19, List.of(
                CellSpec.str(0, "Status", 3),
                CellSpec.str(1, "Tasks", 3),
                CellSpec.str(2, "Hours", 3),
                CellSpec.str(3, "Share", 3),
                CellSpec.str(4, "Notes", 3))));

        double totalPlan = Math.max(0.01, report.plannedHours());
        String[] stNames = {"Completed", "Partially Completed", "Pending", "Skipped"};
        int[] stCounts = {report.completedCount(), report.partiallyCompletedCount(), report.pendingCount(), report.skippedCount()};
        double[] stHours = {report.completedHours(), report.partiallyCompletedHours(), report.pendingHours(), report.skippedHours()};
        List<String> statusLabels = new ArrayList<>();
        List<Double> statusVals = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            int rowIdx = 9 + i;
            boolean zebra = i % 2 == 1;
            rows.add(new RowSpec(rowIdx, 18, List.of(
                    CellSpec.str(0, stNames[i], zebra ? 8 : 0),
                    CellSpec.num(1, stCounts[i], 12),
                    CellSpec.num(2, stHours[i], zebra ? 9 : 6),
                    CellSpec.num(3, stHours[i] / totalPlan, zebra ? 10 : 7),
                    CellSpec.str(4, stCounts[i] + " task(s)", zebra ? 8 : 0))));
            statusLabels.add(stNames[i]);
            statusVals.add(stHours[i]);
        }

        // Row 14+: Category Allocation Table
        int rowCursor = 14;
        rows.add(new RowSpec(rowCursor, 20, List.of(
                CellSpec.str(0, "Category Time Allocation (Pie Chart Source)", 11),
                CellSpec.str(1, "", 11), CellSpec.str(2, "", 11), CellSpec.str(3, "", 11),
                CellSpec.str(4, "", 11), CellSpec.str(5, "", 11), CellSpec.str(6, "", 11))));
        merges.add("A" + rowCursor + ":G" + rowCursor);
        rowCursor++;
        rows.add(new RowSpec(rowCursor, 19, List.of(
                CellSpec.str(0, "Category", 3),
                CellSpec.str(1, "Tasks", 3),
                CellSpec.str(2, "Planned Hours", 3),
                CellSpec.str(3, "Completed Hours", 3),
                CellSpec.str(4, "Productive Hours", 3),
                CellSpec.str(5, "Completion %", 3),
                CellSpec.str(6, "Share %", 3))));
        rowCursor++;

        int catStartRow = rowCursor;
        List<String> catLabels = new ArrayList<>();
        List<Double> catPlanned = new ArrayList<>();
        List<CategoryAllocationDto> cats = report.categoryBreakdown();
        if (cats != null && !cats.isEmpty()) {
            for (int i = 0; i < cats.size(); i++) {
                var cat = cats.get(i);
                boolean zebra = i % 2 == 1;
                rows.add(new RowSpec(rowCursor, 18, List.of(
                        CellSpec.str(0, cat.categoryName(), zebra ? 8 : 0),
                        CellSpec.num(1, cat.activityCount(), 12),
                        CellSpec.num(2, cat.plannedHours(), zebra ? 9 : 6),
                        CellSpec.num(3, cat.completedHours(), zebra ? 9 : 6),
                        CellSpec.num(4, cat.actualProductiveHours(), zebra ? 9 : 6),
                        CellSpec.num(5, cat.completionPercentage() / 100.0, zebra ? 10 : 7),
                        CellSpec.num(6, cat.plannedHours() / totalPlan, zebra ? 10 : 7))));
                catLabels.add(cat.categoryName());
                catPlanned.add(cat.plannedHours());
                rowCursor++;
            }
        } else {
            rows.add(new RowSpec(rowCursor, 18, List.of(
                    CellSpec.str(0, "No categories recorded", 0),
                    CellSpec.num(1, 0, 12), CellSpec.num(2, 0, 6), CellSpec.num(3, 0, 6),
                    CellSpec.num(4, 0, 6), CellSpec.num(5, 0, 7), CellSpec.num(6, 0, 7))));
            rowCursor++;
        }
        int catEndRow = rowCursor - 1;

        // Trend Table (+1 spacer row)
        rowCursor++;
        rows.add(new RowSpec(rowCursor, 20, List.of(
                CellSpec.str(0, "Productivity Trend Breakdown (Column Graph Source)", 11),
                CellSpec.str(1, "", 11), CellSpec.str(2, "", 11), CellSpec.str(3, "", 11),
                CellSpec.str(4, "", 11), CellSpec.str(5, "", 11), CellSpec.str(6, "", 11))));
        merges.add("A" + rowCursor + ":G" + rowCursor);
        rowCursor++;
        rows.add(new RowSpec(rowCursor, 19, List.of(
                CellSpec.str(0, "Period", 3),
                CellSpec.str(1, "Planned Hours", 3),
                CellSpec.str(2, "Completed Hours", 3),
                CellSpec.str(3, "Productive Hours", 3),
                CellSpec.str(4, "Completion %", 3))));
        rowCursor++;

        int trendStartRow = rowCursor;
        List<String> trendLabels = new ArrayList<>();
        List<Double> trendPlanned = new ArrayList<>();
        List<Double> trendCompleted = new ArrayList<>();
        List<Double> trendProductive = new ArrayList<>();
        List<TrendPointDto> pts = report.trendPoints() != null && !report.trendPoints().isEmpty()
                ? report.trendPoints()
                : List.of(new TrendPointDto(report.periodLabel(), report.startDate(), report.endDate(),
                report.plannedHours(), report.completedHours(), report.actualProductiveHours(),
                report.overallCompletionPercentage()));
        for (int i = 0; i < pts.size(); i++) {
            var pt = pts.get(i);
            boolean zebra = i % 2 == 1;
            rows.add(new RowSpec(rowCursor, 18, List.of(
                    CellSpec.str(0, pt.label(), zebra ? 8 : 0),
                    CellSpec.num(1, pt.plannedHours(), zebra ? 9 : 6),
                    CellSpec.num(2, pt.completedHours(), zebra ? 9 : 6),
                    CellSpec.num(3, pt.actualProductiveHours(), zebra ? 9 : 6),
                    CellSpec.num(4, pt.completionPercentage() / 100.0, zebra ? 10 : 7))));
            trendLabels.add(pt.label());
            trendPlanned.add(pt.plannedHours());
            trendCompleted.add(pt.completedHours());
            trendProductive.add(pt.actualProductiveHours());
            rowCursor++;
        }
        int trendEndRow = rowCursor - 1;

        StringBuilder sheet = new StringBuilder();
        sheet.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>");
        sheet.append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">");
        sheet.append("<cols>");
        sheet.append("<col min=\"1\" max=\"1\" width=\"28\" customWidth=\"1\"/>");
        sheet.append("<col min=\"2\" max=\"2\" width=\"16\" customWidth=\"1\"/>");
        sheet.append("<col min=\"3\" max=\"3\" width=\"16\" customWidth=\"1\"/>");
        sheet.append("<col min=\"4\" max=\"4\" width=\"17\" customWidth=\"1\"/>");
        sheet.append("<col min=\"5\" max=\"5\" width=\"17\" customWidth=\"1\"/>");
        sheet.append("<col min=\"6\" max=\"6\" width=\"15\" customWidth=\"1\"/>");
        sheet.append("<col min=\"7\" max=\"7\" width=\"16\" customWidth=\"1\"/>");
        sheet.append("</cols>");
        sheet.append("<sheetData>");
        for (RowSpec row : rows) {
            sheet.append("<row r=\"").append(row.rowNum()).append("\" ht=\"").append(row.height()).append("\" customHeight=\"1\">");
            for (CellSpec cell : row.cells()) {
                String ref = String.valueOf((char) ('A' + cell.colIdx())) + row.rowNum();
                if (cell.isNumeric()) {
                    sheet.append("<c r=\"").append(ref).append("\" s=\"").append(cell.styleIdx())
                            .append("\"><v>").append(String.format(Locale.US, "%.4f", cell.numVal())).append("</v></c>");
                } else {
                    sheet.append("<c r=\"").append(ref).append("\" s=\"").append(cell.styleIdx())
                            .append("\" t=\"inlineStr\"><is><t>").append(xmlEscape(cell.strVal())).append("</t></is></c>");
                }
            }
            sheet.append("</row>");
        }
        sheet.append("</sheetData>");
        sheet.append("<mergeCells count=\"").append(merges.size()).append("\">");
        for (String ref : merges) {
            sheet.append("<mergeCell ref=\"").append(ref).append("\"/>");
        }
        sheet.append("</mergeCells>");
        sheet.append("<drawing r:id=\"rId1\"/>");
        sheet.append("</worksheet>");

        boolean useCategoryPie = !catLabels.isEmpty();
        return new SheetLayout(
                sheet.toString(),
                useCategoryPie ? "Category Time Allocation (Hours)" : "Status Hours Allocation",
                useCategoryPie ? "ProductivityReport!$A$" + catStartRow + ":$A$" + catEndRow : "ProductivityReport!$A$9:$A$12",
                useCategoryPie ? "ProductivityReport!$C$" + catStartRow + ":$C$" + catEndRow : "ProductivityReport!$C$9:$C$12",
                useCategoryPie ? catLabels : statusLabels,
                useCategoryPie ? catPlanned : statusVals,
                "ProductivityReport!$A$" + trendStartRow + ":$A$" + trendEndRow,
                "ProductivityReport!$B$" + trendStartRow + ":$B$" + trendEndRow,
                "ProductivityReport!$C$" + trendStartRow + ":$C$" + trendEndRow,
                "ProductivityReport!$D$" + trendStartRow + ":$D$" + trendEndRow,
                trendLabels, trendPlanned, trendCompleted, trendProductive);
    }

    private String buildStylesXml() {
        return """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                  <numFmts count="2">
                    <numFmt numFmtId="164" formatCode="0.00&quot;h&quot;"/>
                    <numFmt numFmtId="165" formatCode="0.0%"/>
                  </numFmts>
                  <fonts count="5">
                    <font><sz val="10"/><color rgb="FF1E293B"/><name val="Calibri"/></font>
                    <font><b/><sz val="14"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>
                    <font><i/><sz val="10"/><color rgb="FF1E40AF"/><name val="Calibri"/></font>
                    <font><b/><sz val="10"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>
                    <font><b/><sz val="11"/><color rgb="FF1E3A8A"/><name val="Calibri"/></font>
                  </fonts>
                  <fills count="7">
                    <fill><patternFill patternType="none"/></fill>
                    <fill><patternFill patternType="gray125"/></fill>
                    <fill><patternFill patternType="solid"><fgColor rgb="FF1E3A8A"/></patternFill></fill>
                    <fill><patternFill patternType="solid"><fgColor rgb="FFDBEAFE"/></patternFill></fill>
                    <fill><patternFill patternType="solid"><fgColor rgb="FF2563EB"/></patternFill></fill>
                    <fill><patternFill patternType="solid"><fgColor rgb="FFEFF6FF"/></patternFill></fill>
                    <fill><patternFill patternType="solid"><fgColor rgb="FFF8FAFC"/></patternFill></fill>
                  </fills>
                  <borders count="2">
                    <border><left/><right/><top/><bottom/><diagonal/></border>
                    <border>
                      <left style="thin"><color rgb="FFCBD5E1"/></left>
                      <right style="thin"><color rgb="FFCBD5E1"/></right>
                      <top style="thin"><color rgb="FFCBD5E1"/></top>
                      <bottom style="thin"><color rgb="FFCBD5E1"/></bottom>
                      <diagonal/>
                    </border>
                  </borders>
                  <cellStyleXfs count="1">
                    <xf numFmtId="0" fontId="0" fillId="0" borderId="0"/>
                  </cellStyleXfs>
                  <cellXfs count="13">
                    <xf numFmtId="0" fontId="0" fillId="0" borderId="1" applyBorder="1"/>
                    <xf numFmtId="0" fontId="1" fillId="2" borderId="0" applyFont="1" applyFill="1" applyAlignment="1"><alignment vertical="center"/></xf>
                    <xf numFmtId="0" fontId="2" fillId="3" borderId="0" applyFont="1" applyFill="1" applyAlignment="1"><alignment vertical="center"/></xf>
                    <xf numFmtId="0" fontId="3" fillId="4" borderId="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment vertical="center"/></xf>
                    <xf numFmtId="0" fontId="4" fillId="5" borderId="1" applyFont="1" applyFill="1" applyBorder="1"/>
                    <xf numFmtId="164" fontId="4" fillId="5" borderId="1" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1"/>
                    <xf numFmtId="164" fontId="0" fillId="0" borderId="1" applyNumberFormat="1" applyBorder="1"/>
                    <xf numFmtId="165" fontId="0" fillId="0" borderId="1" applyNumberFormat="1" applyBorder="1"/>
                    <xf numFmtId="0" fontId="0" fillId="6" borderId="1" applyFill="1" applyBorder="1"/>
                    <xf numFmtId="164" fontId="0" fillId="6" borderId="1" applyNumberFormat="1" applyFill="1" applyBorder="1"/>
                    <xf numFmtId="165" fontId="0" fillId="6" borderId="1" applyNumberFormat="1" applyFill="1" applyBorder="1"/>
                    <xf numFmtId="0" fontId="4" fillId="3" borderId="1" applyFont="1" applyFill="1" applyBorder="1"/>
                    <xf numFmtId="1" fontId="0" fillId="0" borderId="1" applyNumberFormat="1" applyBorder="1"/>
                  </cellXfs>
                  <cellStyles count="1">
                    <cellStyle name="Normal" xfId="0" builtinId="0"/>
                  </cellStyles>
                </styleSheet>
                """;
    }

    private String buildDrawingXml() {
        return """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <xdr:wsDr xmlns:xdr="http://schemas.openxmlformats.org/drawingml/2006/spreadsheetDrawing"
                          xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main"
                          xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                  <xdr:twoCellAnchor>
                    <xdr:from><xdr:col>8</xdr:col><xdr:colOff>0</xdr:colOff><xdr:row>1</xdr:row><xdr:rowOff>0</xdr:rowOff></xdr:from>
                    <xdr:to><xdr:col>16</xdr:col><xdr:colOff>0</xdr:colOff><xdr:row>17</xdr:row><xdr:rowOff>0</xdr:rowOff></xdr:to>
                    <xdr:graphicFrame macro="">
                      <xdr:nvGraphicFramePr>
                        <xdr:cNvPr id="2" name="CategoryPieChart"/>
                        <xdr:cNvGraphicFramePr/>
                      </xdr:nvGraphicFramePr>
                      <xdr:xfrm><a:off x="0" y="0"/><a:ext cx="0" cy="0"/></xdr:xfrm>
                      <a:graphic>
                        <a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/chart">
                          <c:chart xmlns:c="http://schemas.openxmlformats.org/drawingml/2006/chart" r:id="rId1"/>
                        </a:graphicData>
                      </a:graphic>
                    </xdr:graphicFrame>
                    <xdr:clientData/>
                  </xdr:twoCellAnchor>
                  <xdr:twoCellAnchor>
                    <xdr:from><xdr:col>8</xdr:col><xdr:colOff>0</xdr:colOff><xdr:row>19</xdr:row><xdr:rowOff>0</xdr:rowOff></xdr:from>
                    <xdr:to><xdr:col>16</xdr:col><xdr:colOff>0</xdr:colOff><xdr:row>36</xdr:row><xdr:rowOff>0</xdr:rowOff></xdr:to>
                    <xdr:graphicFrame macro="">
                      <xdr:nvGraphicFramePr>
                        <xdr:cNvPr id="3" name="ProductivityTrendChart"/>
                        <xdr:cNvGraphicFramePr/>
                      </xdr:nvGraphicFramePr>
                      <xdr:xfrm><a:off x="0" y="0"/><a:ext cx="0" cy="0"/></xdr:xfrm>
                      <a:graphic>
                        <a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/chart">
                          <c:chart xmlns:c="http://schemas.openxmlformats.org/drawingml/2006/chart" r:id="rId2"/>
                        </a:graphicData>
                      </a:graphic>
                    </xdr:graphicFrame>
                    <xdr:clientData/>
                  </xdr:twoCellAnchor>
                </xdr:wsDr>
                """;
    }

    private String buildPieChartXml(SheetLayout l) {
        StringBuilder sb = new StringBuilder();
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>");
        sb.append("<c:chartSpace xmlns:c=\"http://schemas.openxmlformats.org/drawingml/2006/chart\" xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\">");
        sb.append("<c:lang val=\"en-US\"/>");
        sb.append("<c:roundedCorners val=\"1\"/>");
        sb.append("<c:chart>");
        sb.append("<c:title><c:tx><c:rich><a:bodyPr/><a:lstStyle/><a:p><a:r><a:rPr lang=\"en-US\" b=\"1\" sz=\"1200\"/><a:t>")
                .append(xmlEscape(l.pieTitle())).append("</a:t></a:r></a:p></c:rich></c:tx><c:overlay val=\"0\"/></c:title>");
        sb.append("<c:autoTitleDeleted val=\"0\"/>");
        sb.append("<c:plotArea><c:layout/><c:pieChart>");
        sb.append("<c:varyColors val=\"1\"/>");
        sb.append("<c:ser><c:idx val=\"0\"/><c:order val=\"0\"/>");
        sb.append("<c:tx><c:v>Hours</c:v></c:tx>");
        sb.append("<c:cat><c:strRef><c:f>").append(xmlEscape(l.pieCatFormula())).append("</c:f>");
        appendStrCache(sb, l.pieLabels());
        sb.append("</c:strRef></c:cat>");
        sb.append("<c:val><c:numRef><c:f>").append(xmlEscape(l.pieValFormula())).append("</c:f>");
        appendNumCache(sb, l.pieValues());
        sb.append("</c:numRef></c:val>");
        sb.append("</c:ser>");
        sb.append("<c:dLbls><c:showLegendKey val=\"0\"/><c:showVal val=\"0\"/><c:showCatName val=\"1\"/><c:showSerName val=\"0\"/><c:showPercent val=\"1\"/></c:dLbls>");
        sb.append("</c:pieChart></c:plotArea>");
        sb.append("<c:legend><c:legendPos val=\"r\"/><c:overlay val=\"0\"/></c:legend>");
        sb.append("<c:plotVisOnly val=\"1\"/>");
        sb.append("</c:chart></c:chartSpace>");
        return sb.toString();
    }

    private String buildBarChartXml(SheetLayout l) {
        StringBuilder sb = new StringBuilder();
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>");
        sb.append("<c:chartSpace xmlns:c=\"http://schemas.openxmlformats.org/drawingml/2006/chart\" xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\">");
        sb.append("<c:lang val=\"en-US\"/>");
        sb.append("<c:roundedCorners val=\"1\"/>");
        sb.append("<c:chart>");
        sb.append("<c:title><c:tx><c:rich><a:bodyPr/><a:lstStyle/><a:p><a:r><a:rPr lang=\"en-US\" b=\"1\" sz=\"1200\"/><a:t>Productivity Trend (Hours)</a:t></a:r></a:p></c:rich></c:tx><c:overlay val=\"0\"/></c:title>");
        sb.append("<c:autoTitleDeleted val=\"0\"/>");
        sb.append("<c:plotArea><c:layout/><c:barChart>");
        sb.append("<c:barDir val=\"col\"/><c:grouping val=\"clustered\"/><c:varyColors val=\"0\"/>");
        appendBarSeries(sb, 0, "Planned Hours", "2563EB", l.trendCatFormula(), l.trendPlanFormula(), l.trendLabels(), l.trendPlanned());
        appendBarSeries(sb, 1, "Completed Hours", "10B981", l.trendCatFormula(), l.trendCompFormula(), l.trendLabels(), l.trendCompleted());
        appendBarSeries(sb, 2, "Productive Hours", "0EA5E9", l.trendCatFormula(), l.trendProdFormula(), l.trendLabels(), l.trendProductive());
        sb.append("<c:axId val=\"1001\"/><c:axId val=\"1002\"/>");
        sb.append("</c:barChart>");
        sb.append("<c:catAx><c:axId val=\"1001\"/><c:scaling><c:orientation val=\"minMax\"/></c:scaling><c:delete val=\"0\"/><c:axPos val=\"b\"/><c:crossAx val=\"1002\"/><c:crosses val=\"autoZero\"/></c:catAx>");
        sb.append("<c:valAx><c:axId val=\"1002\"/><c:scaling><c:orientation val=\"minMax\"/></c:scaling><c:delete val=\"0\"/><c:axPos val=\"l\"/><c:majorGridlines/><c:crossAx val=\"1001\"/><c:crosses val=\"autoZero\"/></c:valAx>");
        sb.append("</c:plotArea>");
        sb.append("<c:legend><c:legendPos val=\"b\"/><c:overlay val=\"0\"/></c:legend>");
        sb.append("<c:plotVisOnly val=\"1\"/>");
        sb.append("</c:chart></c:chartSpace>");
        return sb.toString();
    }

    private void appendBarSeries(StringBuilder sb, int idx, String seriesName, String hexColor,
                                 String catFormula, String valFormula, List<String> labels, List<Double> values) {
        sb.append("<c:ser><c:idx val=\"").append(idx).append("\"/><c:order val=\"").append(idx).append("\"/>");
        sb.append("<c:tx><c:v>").append(xmlEscape(seriesName)).append("</c:v></c:tx>");
        sb.append("<c:spPr><a:solidFill><a:srgbClr val=\"").append(hexColor).append("\"/></a:solidFill></c:spPr>");
        sb.append("<c:cat><c:strRef><c:f>").append(xmlEscape(catFormula)).append("</c:f>");
        appendStrCache(sb, labels);
        sb.append("</c:strRef></c:cat>");
        sb.append("<c:val><c:numRef><c:f>").append(xmlEscape(valFormula)).append("</c:f>");
        appendNumCache(sb, values);
        sb.append("</c:numRef></c:val></c:ser>");
    }

    private void appendStrCache(StringBuilder sb, List<String> values) {
        sb.append("<c:strCache><c:ptCount val=\"").append(values.size()).append("\"/>");
        for (int i = 0; i < values.size(); i++) {
            sb.append("<c:pt idx=\"").append(i).append("\"><c:v>").append(xmlEscape(values.get(i))).append("</c:v></c:pt>");
        }
        sb.append("</c:strCache>");
    }

    private void appendNumCache(StringBuilder sb, List<Double> values) {
        sb.append("<c:numCache><c:formatCode>0.00\"h\"</c:formatCode><c:ptCount val=\"").append(values.size()).append("\"/>");
        for (int i = 0; i < values.size(); i++) {
            sb.append("<c:pt idx=\"").append(i).append("\"><c:v>").append(String.format(Locale.US, "%.4f", values.get(i))).append("</c:v></c:pt>");
        }
        sb.append("</c:numCache>");
    }

    private String xmlEscape(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    private void writeZipEntry(ZipOutputStream zip, String name, String content) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(content.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    private byte[] buildPdfBytes(String contentStream) {
        byte[] streamBytes = contentStream.getBytes(StandardCharsets.US_ASCII);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        List<Integer> offsets = new ArrayList<>();
        writeAscii(out, "%PDF-1.4\n");

        offsets.add(out.size());
        writeAscii(out, "1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n");

        offsets.add(out.size());
        writeAscii(out, "2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n");

        offsets.add(out.size());
        writeAscii(out, "3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Resources << /Font << /F1 4 0 R /F2 5 0 R >> >> /Contents 6 0 R >>\nendobj\n");

        offsets.add(out.size());
        writeAscii(out, "4 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>\nendobj\n");

        offsets.add(out.size());
        writeAscii(out, "5 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold >>\nendobj\n");

        offsets.add(out.size());
        writeAscii(out, "6 0 obj\n<< /Length " + streamBytes.length + " >>\nstream\n");
        out.writeBytes(streamBytes);
        writeAscii(out, "endstream\nendobj\n");

        int xrefStart = out.size();
        writeAscii(out, "xref\n0 7\n0000000000 65535 f \n");
        for (int offset : offsets) {
            writeAscii(out, String.format(Locale.US, "%010d 00000 n \n", offset));
        }
        writeAscii(out, "trailer\n<< /Size 7 /Root 1 0 R >>\nstartxref\n" + xrefStart + "\n%%EOF\n");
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

    private record PieSlice(String label, double value, String colorHex) {
    }

    private record RowSpec(int rowNum, int height, List<CellSpec> cells) {
    }

    private record CellSpec(int colIdx, boolean isNumeric, String strVal, double numVal, int styleIdx) {
        static CellSpec str(int colIdx, String val, int styleIdx) {
            return new CellSpec(colIdx, false, val == null ? "" : val, 0.0, styleIdx);
        }

        static CellSpec num(int colIdx, double val, int styleIdx) {
            return new CellSpec(colIdx, true, null, val, styleIdx);
        }
    }

    private record SheetLayout(
            String sheetXml,
            String pieTitle,
            String pieCatFormula,
            String pieValFormula,
            List<String> pieLabels,
            List<Double> pieValues,
            String trendCatFormula,
            String trendPlanFormula,
            String trendCompFormula,
            String trendProdFormula,
            List<String> trendLabels,
            List<Double> trendPlanned,
            List<Double> trendCompleted,
            List<Double> trendProductive
    ) {
    }
}
