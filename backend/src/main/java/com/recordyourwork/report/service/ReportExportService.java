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
     * Generates a styled OOXML .xlsx analytics workbook with soft pastel color surfaces and 3 native charts
     * (Pie Chart, Gradient Clustered Column Graph, and Smooth Line Trend Graph).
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
                      <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-package.spreadsheetml.sheet.main+xml"/>
                      <Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-package.spreadsheetml.styles+xml"/>
                      <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-package.spreadsheetml.worksheet+xml"/>
                      <Override PartName="/xl/drawings/drawing1.xml" ContentType="application/vnd.openxmlformats-package.drawing+xml"/>
                      <Override PartName="/xl/charts/chart1.xml" ContentType="application/vnd.openxmlformats-package.drawingml.chart+xml"/>
                      <Override PartName="/xl/charts/chart2.xml" ContentType="application/vnd.openxmlformats-package.drawingml.chart+xml"/>
                      <Override PartName="/xl/charts/chart3.xml" ContentType="application/vnd.openxmlformats-package.drawingml.chart+xml"/>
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
                      <Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/chart" Target="../charts/chart3.xml"/>
                    </Relationships>
                    """);

            writeZipEntry(zip, "xl/drawings/drawing1.xml", buildDrawingXml());
            writeZipEntry(zip, "xl/charts/chart1.xml", buildPieChartXml(layout));
            writeZipEntry(zip, "xl/charts/chart2.xml", buildBarChartXml(layout));
            writeZipEntry(zip, "xl/charts/chart3.xml", buildTrendLineChartXml(layout));
            writeZipEntry(zip, "xl/worksheets/sheet1.xml", layout.sheetXml());

            zip.finish();
            return baos.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to generate XLSX export", ex);
        }
    }

    /**
     * Generates a PDF 1.4 executive infographic featuring native PDF axial gradients,
     * translucent glassmorphic rounded cards with soft shadows, vector Pie/Donut chart,
     * gradient Column + Trend Line graph, and styled data tables.
     */
    public byte[] exportPdf(ProductivityReportResponse report) {
        StringBuilder cs = new StringBuilder();

        // Ambient diagonal gradient mesh backdrop + subtle decorative glass orbs
        fillGradientRect(cs, 0, 0, 612, 792, "ShMeshBg");
        cs.append("/GSSoftOrb gs\n");
        drawFilledCircle(cs, 68, 728, 128, 0.22, 0.74, 0.97);
        drawFilledCircle(cs, 560, 688, 146, 0.55, 0.36, 0.96);
        drawFilledCircle(cs, 510, 96, 130, 0.08, 0.72, 0.65);
        cs.append("/GSOpaque gs\n");

        // Floating rounded Executive Gradient Header Card with drop shadow
        drawGlassCardShadow(cs, 28, 704, 556, 68, 14);
        fillRoundedGradientRect(cs, 28, 704, 556, 68, 14, "ShBanner");
        fillRoundedRect(cs, 28, 704, 556, 4, 2, 0.220, 0.741, 0.973); // Cyan bottom highlight rim
        strokeRoundedGlassHighlight(cs, 28, 704, 556, 68, 14, 0.9);
        drawText(cs, "F2", 16.5, 44, 744, 1.0, 1.0, 1.0, "RecordYourWork - Productivity Analytics");
        drawText(cs, "F1", 9.5, 44, 726, 0.88, 0.94, 1.0,
                report.period().name() + "  |  " + report.periodLabel()
                        + " (" + report.startDate() + " to " + report.endDate() + ")  |  TZ: " + report.timezone());

        if (report.previousPeriodComparison() != null) {
            var cmp = report.previousPeriodComparison();
            String deltaText = String.format(Locale.US, "vs %s: %+.1f%% completion (%+.2fh)",
                    truncate(cmp.previousLabel(), 18), cmp.completionDeltaPercentage(), cmp.completedHoursDelta());
            drawText(cs, "F2", 8.5, 44, 712, 0.74, 0.95, 1.0, deltaText);
        }

        // 4 Glassmorphic Gradient KPI Cards (y = 626..690)
        String[] kpiLabels = {"Planned Hours", "Completed Hours", "Actual Productive", "Completion Rate"};
        String[] kpiValues = {
                String.format(Locale.US, "%.2fh", report.plannedHours()),
                String.format(Locale.US, "%.2fh", report.completedHours()),
                String.format(Locale.US, "%.2fh", report.actualProductiveHours()),
                String.format(Locale.US, "%.1f%%", report.overallCompletionPercentage())
        };
        String[] kpiGradShaders = {"ShGlassSky", "ShGlassMint", "ShGlassCyan", "ShGlassViolet"};
        String[] kpiBarShaders = {"ShBarBlue", "ShBarGreen", "ShBanner", "ShBarViolet"};
        double[][] kpiTextColors = {
                {0.114, 0.306, 0.847},
                {0.020, 0.588, 0.412},
                {0.008, 0.518, 0.780},
                {0.427, 0.157, 0.851}
        };
        for (int i = 0; i < 4; i++) {
            double x = 28 + i * 141;
            drawGlassCardShadow(cs, x, 626, 132, 64, 12);
            cs.append("/GSGlassCard gs\n");
            fillRoundedGradientRect(cs, x, 626, 132, 64, 12, kpiGradShaders[i]);
            cs.append("/GSOpaque gs\n");
            strokeRoundedGlassHighlight(cs, x, 626, 132, 64, 12, 0.9);
            fillRoundedGradientRect(cs, x + 10, 682, 112, 4, 2, kpiBarShaders[i]);
            drawText(cs, "F1", 8.5, x + 12, 664, 0.30, 0.38, 0.50, kpiLabels[i]);
            drawText(cs, "F2", 15.5, x + 12, 639, kpiTextColors[i][0], kpiTextColors[i][1], kpiTextColors[i][2], kpiValues[i]);
        }

        // Glassmorphic Status Summary Card + Segmented Color Bar (y = 582..616)
        drawGlassCardShadow(cs, 28, 582, 556, 34, 10);
        cs.append("/GSGlassCard gs\n");
        fillRoundedGradientRect(cs, 28, 582, 556, 34, 10, "ShGlassSky");
        cs.append("/GSOpaque gs\n");
        strokeRoundedGlassHighlight(cs, 28, 582, 556, 34, 10, 0.8);
        drawText(cs, "F2", 8.4, 40, 601, 0.13, 0.20, 0.34,
                String.format(Locale.US,
                        "Tasks: %d   |   Completed: %d (%.2fh)   |   Partial: %d (%.2fh)   |   Pending: %d (%.2fh)   |   Skipped: %d (%.2fh)",
                        report.totalActivities(),
                        report.completedCount(), report.completedHours(),
                        report.partiallyCompletedCount(), report.partiallyCompletedHours(),
                        report.pendingCount(), report.pendingHours(),
                        report.skippedCount(), report.skippedHours()));
        drawStatusProgressStrip(cs, report, 40, 589, 532, 6);

        // Charts Row (y = 376..570)
        // Left Glass Card: Pie / Donut Chart (x = 28..298)
        drawGlassCardShadow(cs, 28, 376, 270, 194, 14);
        cs.append("/GSGlassCard gs\n");
        fillRoundedGradientRect(cs, 28, 376, 270, 194, 14, "ShGlassCard");
        cs.append("/GSOpaque gs\n");
        strokeRoundedGlassHighlight(cs, 28, 376, 270, 194, 14, 1.0);
        drawText(cs, "F2", 10.8, 42, 550, 0.118, 0.161, 0.231, "Time Allocation Pie Chart");
        drawPieChartToPdf(cs, report);

        // Right Glass Card: Gradient Bar + Trend Line Graph (x = 310..584)
        drawGlassCardShadow(cs, 310, 376, 274, 194, 14);
        cs.append("/GSGlassCard gs\n");
        fillRoundedGradientRect(cs, 310, 376, 274, 194, 14, "ShGlassCard");
        cs.append("/GSOpaque gs\n");
        strokeRoundedGlassHighlight(cs, 310, 376, 274, 194, 14, 1.0);
        drawText(cs, "F2", 10.8, 324, 550, 0.118, 0.161, 0.231, "Productivity Trend Graph");
        fillRoundedGradientRect(cs, 476, 551, 9, 9, 2, "ShBarBlue");
        drawText(cs, "F1", 7.5, 488, 552, 0.32, 0.40, 0.52, "Planned");
        fillRoundedGradientRect(cs, 524, 551, 9, 9, 2, "ShBarGreen");
        drawText(cs, "F1", 7.5, 536, 552, 0.32, 0.40, 0.52, "Productive");
        drawTrendChartToPdf(cs, report);

        // Tables Section inside Glassmorphic Panels (y = 46..364)
        double cursorY = 362;
        cursorY = drawCategoryTableToPdf(cs, report, cursorY);
        cursorY -= 12;
        if (cursorY > 98) {
            drawTrendTableToPdf(cs, report, cursorY);
        }

        // Clean Glass Footer
        fillRect(cs, 28, 36, 556, 0.8, 0.78, 0.84, 0.94);
        drawText(cs, "F1", 8, 28, 22, 0.36, 0.44, 0.56,
                "RecordYourWork Executive Analytics  |  " + report.periodLabel() + " (" + report.startDate() + " to " + report.endDate() + ")");

        return buildPdfBytes(cs.toString());
    }

    private void drawStatusProgressStrip(StringBuilder cs, ProductivityReportResponse r, double x, double y, double w, double h) {
        fillRoundedRect(cs, x, y, w, h, 3, 0.86, 0.90, 0.96);
        int total = r.completedCount() + r.partiallyCompletedCount() + r.pendingCount() + r.skippedCount();
        if (total <= 0) return;

        int[] counts = {r.completedCount(), r.partiallyCompletedCount(), r.pendingCount(), r.skippedCount()};
        double[][] colors = {
                {0.063, 0.725, 0.506},
                {0.961, 0.620, 0.043},
                {0.231, 0.510, 0.965},
                {0.937, 0.267, 0.267}
        };
        double curX = x;
        for (int i = 0; i < counts.length; i++) {
            if (counts[i] <= 0) continue;
            double segW = w * ((double) counts[i] / total);
            fillRoundedRect(cs, curX, y, Math.max(4, segW), h, 2, colors[i][0], colors[i][1], colors[i][2]);
            curX += segW;
        }
    }

    private void drawPieChartToPdf(StringBuilder cs, ProductivityReportResponse report) {
        List<PieSlice> slices = buildPieSlices(report);
        double cx = 104;
        double cy = 462;
        double outerR = 54;
        double innerR = 25;

        double total = slices.stream().mapToDouble(PieSlice::value).sum();
        // Subtle halo shadow ring under pie
        cs.append("/GSSoftHalo gs\n");
        drawFilledCircle(cs, cx, cy - 2, outerR + 4, 0.23, 0.51, 0.96);
        cs.append("/GSOpaque gs\n");

        if (total <= 0.0) {
            drawFilledCircle(cs, cx, cy, outerR, 0.886, 0.910, 0.941);
            drawFilledCircle(cs, cx, cy, innerR, 0.98, 0.99, 1.0);
            drawText(cs, "F1", 8, cx - 16, cy - 3, 0.45, 0.52, 0.60, "No Data");
            return;
        }

        if (slices.size() == 1) {
            double[] rgb = parseHexRgb(slices.get(0).colorHex());
            drawFilledCircle(cs, cx, cy, outerR, rgb[0], rgb[1], rgb[2]);
            // Gloss arc rim
            cs.append("1.0 1.0 1.0 RG 1.4 w ");
            strokeCircle(cs, cx, cy, outerR);
        } else {
            double currentDeg = 90.0;
            for (PieSlice slice : slices) {
                double sweepDeg = (slice.value() / total) * 360.0;
                if (sweepDeg <= 0.1) continue;
                double endDeg = currentDeg - sweepDeg;
                double[] rgb = parseHexRgb(slice.colorHex());
                drawPieWedge(cs, cx, cy, outerR, currentDeg, endDeg, rgb[0], rgb[1], rgb[2]);
                currentDeg = endDeg;
            }
        }

        // Frosted white center donut cutout + stats
        drawFilledCircle(cs, cx, cy, innerR, 0.985, 0.992, 1.0);
        cs.append("0.88 0.92 0.98 RG 1.0 w ");
        strokeCircle(cs, cx, cy, innerR);
        drawText(cs, "F2", 9.5, cx - 14, cy + 2, 0.118, 0.161, 0.231,
                String.format(Locale.US, "%.1fh", total));
        drawText(cs, "F1", 7.0, cx - 14, cy - 10, 0.36, 0.44, 0.55,
                String.format(Locale.US, "%.0f%% done", report.overallCompletionPercentage()));

        // Right-side Legend pills
        double ly = 516;
        for (int i = 0; i < Math.min(7, slices.size()); i++) {
            PieSlice slice = slices.get(i);
            double[] rgb = parseHexRgb(slice.colorHex());
            double pct = (slice.value() / total) * 100.0;
            fillRoundedRect(cs, 170, ly - 1, 9, 9, 2.5, rgb[0], rgb[1], rgb[2]);
            drawText(cs, "F1", 7.8, 183, ly, 0.16, 0.22, 0.34,
                    truncate(slice.label(), 13) + String.format(Locale.US, " (%.0f%%)", pct));
            ly -= 17;
        }
    }

    private void drawTrendChartToPdf(StringBuilder cs, ProductivityReportResponse report) {
        List<TrendPointDto> raw = report.trendPoints();
        if (raw == null || raw.isEmpty()) {
            drawText(cs, "F1", 8.5, 410, 466, 0.45, 0.52, 0.60, "No trend points in period.");
            return;
        }
        List<TrendPointDto> pts = raw.size() > 10 ? sampleTrends(raw, 10) : raw;
        double maxH = 1.0;
        for (TrendPointDto p : pts) {
            maxH = Math.max(maxH, Math.max(p.plannedHours(), p.actualProductiveHours()));
        }

        double plotX = 348;
        double plotY = 408;
        double plotW = 222;
        double plotH = 122;

        // Subtle inner glass chart panel
        cs.append("/GSSoftHalo gs\n");
        fillRoundedRect(cs, plotX - 4, plotY, plotW + 8, plotH + 6, 8, 0.90, 0.94, 1.0);
        cs.append("/GSOpaque gs\n");

        // Horizontal dashed gridlines & Y ticks
        for (int g = 0; g <= 4; g++) {
            double ratio = g / 4.0;
            double gy = plotY + plotH * ratio;
            cs.append(String.format(Locale.US, "[2 2] 0 d 0.80 0.86 0.94 RG 0.6 w %.2f %.2f m %.2f %.2f l S [] 0 d\n",
                    plotX, gy, plotX + plotW, gy));
            drawText(cs, "F1", 7, plotX - 30, gy - 2, 0.40, 0.48, 0.58,
                    String.format(Locale.US, "%.1fh", maxH * ratio));
        }

        double slotW = plotW / pts.size();
        double barW = Math.max(4.5, Math.min(11.0, slotW * 0.34));
        List<double[]> linePts = new ArrayList<>();

        for (int i = 0; i < pts.size(); i++) {
            TrendPointDto p = pts.get(i);
            double cx = plotX + slotW * (i + 0.5);
            double hPlan = (p.plannedHours() / maxH) * plotH;
            double hProd = (p.actualProductiveHours() / maxH) * plotH;

            if (hPlan > 0.5) {
                fillRoundedGradientRect(cs, cx - barW - 1.0, plotY, barW, hPlan, Math.min(3, hPlan / 2), "ShBarBlue");
            }
            if (hProd > 0.5) {
                fillRoundedGradientRect(cs, cx + 1.0, plotY, barW, hProd, Math.min(3, hProd / 2), "ShBarGreen");
            }
            linePts.add(new double[]{cx, plotY + hProd});

            String shortLbl = p.label().length() > 6 ? p.label().substring(p.label().length() - 5) : p.label();
            drawText(cs, "F1", 6.5, cx - 10, plotY - 12, 0.36, 0.44, 0.55, shortLbl);
        }

        if (linePts.size() > 1) {
            cs.append("0.024 0.588 0.412 RG 1.5 w ");
            for (int i = 0; i < linePts.size(); i++) {
                double[] pt = linePts.get(i);
                cs.append(String.format(Locale.US, "%.2f %.2f %s ", pt[0], pt[1], i == 0 ? "m" : "l"));
            }
            cs.append("S\n");
        }
        for (double[] pt : linePts) {
            drawFilledCircle(cs, pt[0], pt[1], 2.8, 1.0, 1.0, 1.0);
            drawFilledCircle(cs, pt[0], pt[1], 1.9, 0.024, 0.588, 0.412);
        }
    }

    private double drawCategoryTableToPdf(StringBuilder cs, ProductivityReportResponse report, double topY) {
        List<CategoryAllocationDto> cats = report.categoryBreakdown();
        int rowCount = (cats == null || cats.isEmpty()) ? 1 : Math.min(6, cats.size());
        double panelH = 22 + rowCount * 19 + 4;
        double bottomY = topY - panelH;

        drawGlassCardShadow(cs, 28, bottomY, 556, panelH, 12);
        cs.append("/GSGlassCard gs\n");
        fillRoundedGradientRect(cs, 28, bottomY, 556, panelH, 12, "ShGlassCard");
        cs.append("/GSOpaque gs\n");
        strokeRoundedGlassHighlight(cs, 28, bottomY, 556, panelH, 12, 0.9);

        fillRoundedGradientRect(cs, 28, topY - 22, 556, 22, 8, "ShBanner");
        drawText(cs, "F2", 9, 40, topY - 14, 1.0, 1.0, 1.0, "Category Breakdown");
        drawText(cs, "F2", 8.5, 228, topY - 14, 1.0, 1.0, 1.0, "Tasks");
        drawText(cs, "F2", 8.5, 290, topY - 14, 1.0, 1.0, 1.0, "Planned");
        drawText(cs, "F2", 8.5, 366, topY - 14, 1.0, 1.0, 1.0, "Completed");
        drawText(cs, "F2", 8.5, 448, topY - 14, 1.0, 1.0, 1.0, "Productive");
        drawText(cs, "F2", 8.5, 530, topY - 14, 1.0, 1.0, 1.0, "Done %");

        double y = topY - 22;
        if (cats == null || cats.isEmpty()) {
            y -= 19;
            drawText(cs, "F1", 8.5, 40, y + 6, 0.42, 0.50, 0.60, "No category activity records for this period.");
            return bottomY;
        }

        for (int i = 0; i < rowCount; i++) {
            var cat = cats.get(i);
            y -= 19;
            if (i % 2 == 1) {
                cs.append("/GSSoftHalo gs\n");
                fillRect(cs, 30, y, 552, 19, 0.85, 0.91, 0.99);
                cs.append("/GSOpaque gs\n");
            }
            double[] rgb = parseHexRgb(cat.colorCode() != null ? cat.colorCode() : "#" + CHART_HEX_PALETTE[i % CHART_HEX_PALETTE.length]);
            fillRoundedRect(cs, 40, y + 5.5, 8, 8, 2, rgb[0], rgb[1], rgb[2]);
            drawText(cs, "F1", 8.5, 54, y + 6, 0.14, 0.20, 0.30, truncate(cat.categoryName(), 24));
            drawText(cs, "F1", 8.5, 236, y + 6, 0.14, 0.20, 0.30, String.valueOf(cat.activityCount()));
            drawText(cs, "F1", 8.5, 290, y + 6, 0.14, 0.20, 0.30, String.format(Locale.US, "%.2fh", cat.plannedHours()));
            drawText(cs, "F1", 8.5, 366, y + 6, 0.14, 0.20, 0.30, String.format(Locale.US, "%.2fh", cat.completedHours()));
            drawText(cs, "F1", 8.5, 448, y + 6, 0.14, 0.20, 0.30, String.format(Locale.US, "%.2fh", cat.actualProductiveHours()));
            drawText(cs, "F2", 8.5, 530, y + 6, rgb[0], rgb[1], rgb[2], String.format(Locale.US, "%.1f%%", cat.completionPercentage()));
        }
        return bottomY;
    }

    private void drawTrendTableToPdf(StringBuilder cs, ProductivityReportResponse report, double topY) {
        List<TrendPointDto> pts = report.trendPoints().size() > 7 ? sampleTrends(report.trendPoints(), 7) : report.trendPoints();
        int maxRows = Math.min(pts.size(), Math.max(1, (int) ((topY - 72) / 18)));
        double panelH = 22 + maxRows * 18 + 4;
        double bottomY = topY - panelH;

        drawGlassCardShadow(cs, 28, bottomY, 556, panelH, 12);
        cs.append("/GSGlassCard gs\n");
        fillRoundedGradientRect(cs, 28, bottomY, 556, panelH, 12, "ShGlassCard");
        cs.append("/GSOpaque gs\n");
        strokeRoundedGlassHighlight(cs, 28, bottomY, 556, panelH, 12, 0.9);

        fillRoundedGradientRect(cs, 28, topY - 22, 556, 22, 8, "ShBarViolet");
        drawText(cs, "F2", 9, 40, topY - 14, 1.0, 1.0, 1.0, "Trend Breakdown");
        drawText(cs, "F2", 8.5, 240, topY - 14, 1.0, 1.0, 1.0, "Planned");
        drawText(cs, "F2", 8.5, 336, topY - 14, 1.0, 1.0, 1.0, "Completed");
        drawText(cs, "F2", 8.5, 434, topY - 14, 1.0, 1.0, 1.0, "Productive");
        drawText(cs, "F2", 8.5, 524, topY - 14, 1.0, 1.0, 1.0, "Done %");

        double y = topY - 22;
        for (int i = 0; i < maxRows; i++) {
            var pt = pts.get(i);
            y -= 18;
            if (i % 2 == 1) {
                cs.append("/GSSoftHalo gs\n");
                fillRect(cs, 30, y, 552, 18, 0.88, 0.91, 1.0);
                cs.append("/GSOpaque gs\n");
            }
            drawText(cs, "F1", 8.2, 40, y + 5.5, 0.14, 0.20, 0.30, truncate(pt.label(), 28));
            drawText(cs, "F1", 8.2, 240, y + 5.5, 0.14, 0.20, 0.30, String.format(Locale.US, "%.2fh", pt.plannedHours()));
            drawText(cs, "F1", 8.2, 336, y + 5.5, 0.14, 0.20, 0.30, String.format(Locale.US, "%.2fh", pt.completedHours()));
            drawText(cs, "F1", 8.2, 434, y + 5.5, 0.14, 0.20, 0.30, String.format(Locale.US, "%.2fh", pt.actualProductiveHours()));
            drawText(cs, "F2", 8.2, 524, y + 5.5, 0.02, 0.59, 0.41, String.format(Locale.US, "%.1f%%", pt.completionPercentage()));
        }
    }

    private void drawGlassCardShadow(StringBuilder cs, double x, double y, double w, double h, double r) {
        cs.append("/GSShadow gs\n");
        fillRoundedRect(cs, x + 1, y - 3, w, h, r, 0.10, 0.18, 0.42);
        cs.append("/GSOpaque gs\n");
    }

    private void strokeRoundedGlassHighlight(StringBuilder cs, double x, double y, double w, double h, double r, double lineW) {
        cs.append(String.format(Locale.US, "1.0 1.0 1.0 RG %.2f w ", lineW));
        appendRoundedRectPath(cs, x, y, w, h, r);
        cs.append("S\n");
    }

    private void fillGradientRect(StringBuilder cs, double x, double y, double w, double h, String shaderName) {
        cs.append("q ");
        cs.append(String.format(Locale.US, "%.2f %.2f %.2f %.2f re W n ", x, y, w, h));
        cs.append(String.format(Locale.US, "%.2f 0 0 %.2f %.2f %.2f cm /%s sh Q\n", w, h, x, y, shaderName));
    }

    private void fillRoundedGradientRect(StringBuilder cs, double x, double y, double w, double h, double r, String shaderName) {
        double safeR = Math.max(0, Math.min(r, Math.min(w, h) / 2.0));
        cs.append("q ");
        appendRoundedRectPath(cs, x, y, w, h, safeR);
        cs.append("W n ");
        cs.append(String.format(Locale.US, "%.2f 0 0 %.2f %.2f %.2f cm /%s sh Q\n", w, h, x, y, shaderName));
    }

    private void fillRoundedRect(StringBuilder cs, double x, double y, double w, double h, double r,
                                 double red, double green, double blue) {
        double safeR = Math.max(0, Math.min(r, Math.min(w, h) / 2.0));
        cs.append(String.format(Locale.US, "%.3f %.3f %.3f rg ", red, green, blue));
        appendRoundedRectPath(cs, x, y, w, h, safeR);
        cs.append("f\n");
    }

    private void appendRoundedRectPath(StringBuilder cs, double x, double y, double w, double h, double r) {
        if (r <= 0.2) {
            cs.append(String.format(Locale.US, "%.2f %.2f %.2f %.2f re ", x, y, w, h));
            return;
        }
        double k = 0.5522847498 * r;
        cs.append(String.format(Locale.US, "%.2f %.2f m ", x + r, y));
        cs.append(String.format(Locale.US, "%.2f %.2f l ", x + w - r, y));
        cs.append(String.format(Locale.US, "%.2f %.2f %.2f %.2f %.2f %.2f c ", x + w - r + k, y, x + w, y + r - k, x + w, y + r));
        cs.append(String.format(Locale.US, "%.2f %.2f l ", x + w, y + h - r));
        cs.append(String.format(Locale.US, "%.2f %.2f %.2f %.2f %.2f %.2f c ", x + w, y + h - r + k, x + w - r + k, y + h, x + w - r, y + h));
        cs.append(String.format(Locale.US, "%.2f %.2f l ", x + r, y + h));
        cs.append(String.format(Locale.US, "%.2f %.2f %.2f %.2f %.2f %.2f c ", x + r - k, y + h, x, y + h - r + k, x, y + h - r));
        cs.append(String.format(Locale.US, "%.2f %.2f l ", x, y + r));
        cs.append(String.format(Locale.US, "%.2f %.2f %.2f %.2f %.2f %.2f c h ", x, y + r - k, x + r - k, y, x + r, y));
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
        cs.append(String.format(Locale.US, "%.3f %.3f %.3f rg\n", red, green, blue));
        appendCirclePath(cs, cx, cy, r);
        cs.append("f\n");
    }

    private void strokeCircle(StringBuilder cs, double cx, double cy, double r) {
        appendCirclePath(cs, cx, cy, r);
        cs.append("S\n");
    }

    private void appendCirclePath(StringBuilder cs, double cx, double cy, double r) {
        double k = 0.5522847498;
        cs.append(String.format(Locale.US, "%.2f %.2f m\n", cx + r, cy));
        cs.append(String.format(Locale.US, "%.2f %.2f %.2f %.2f %.2f %.2f c\n", cx + r, cy + k * r, cx + k * r, cy + r, cx, cy + r));
        cs.append(String.format(Locale.US, "%.2f %.2f %.2f %.2f %.2f %.2f c\n", cx - k * r, cy + r, cx - r, cy + k * r, cx - r, cy));
        cs.append(String.format(Locale.US, "%.2f %.2f %.2f %.2f %.2f %.2f c\n", cx - r, cy - k * r, cx - k * r, cy - r, cx, cy - r));
        cs.append(String.format(Locale.US, "%.2f %.2f %.2f %.2f %.2f %.2f c\n", cx + k * r, cy - r, cx + r, cy - k * r, cx + r, cy));
    }

    private void fillRect(StringBuilder cs, double x, double y, double w, double h, double r, double g, double b) {
        cs.append(String.format(Locale.US, "%.3f %.3f %.3f rg %.2f %.2f %.2f %.2f re f\n", r, g, b, x, y, w, h));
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
        rows.add(new RowSpec(1, 32, List.of(
                CellSpec.str(0, "RecordYourWork - Executive Productivity Report", 1),
                CellSpec.str(1, "", 1), CellSpec.str(2, "", 1), CellSpec.str(3, "", 1),
                CellSpec.str(4, "", 1), CellSpec.str(5, "", 1), CellSpec.str(6, "", 1))));
        merges.add("A1:G1");

        // Row 2: Subtitle
        String subtitle = report.period().name() + "  |  " + report.periodLabel()
                + " (" + report.startDate() + " to " + report.endDate() + ")  |  Timezone: " + report.timezone();
        rows.add(new RowSpec(2, 22, List.of(
                CellSpec.str(0, subtitle, 2),
                CellSpec.str(1, "", 2), CellSpec.str(2, "", 2), CellSpec.str(3, "", 2),
                CellSpec.str(4, "", 2), CellSpec.str(5, "", 2), CellSpec.str(6, "", 2))));
        merges.add("A2:G2");

        // Row 4-5: Color-coded Pastel KPI Cards
        rows.add(new RowSpec(4, 20, List.of(
                CellSpec.str(0, "Planned Hours", 4),
                CellSpec.str(1, "Completed Hours", 13),
                CellSpec.str(2, "Productive Hours", 4),
                CellSpec.str(3, "Completion Rate", 15),
                CellSpec.str(4, "Total Tasks", 4),
                CellSpec.str(5, "Completed Tasks", 13),
                CellSpec.str(6, "Delta vs Previous", 15))));
        double deltaPct = report.previousPeriodComparison() != null
                ? report.previousPeriodComparison().completionDeltaPercentage() / 100.0 : 0.0;
        rows.add(new RowSpec(5, 24, List.of(
                CellSpec.num(0, report.plannedHours(), 5),
                CellSpec.num(1, report.completedHours(), 14),
                CellSpec.num(2, report.actualProductiveHours(), 5),
                CellSpec.num(3, report.overallCompletionPercentage() / 100.0, 16),
                CellSpec.num(4, report.totalActivities(), 12),
                CellSpec.num(5, report.completedCount(), 12),
                CellSpec.num(6, deltaPct, 16))));

        // Row 7..12: Status Breakdown with distinct soft pastel status row colors (Completed green, Partial amber, Pending blue, Skipped rose)
        rows.add(new RowSpec(7, 21, List.of(
                CellSpec.str(0, "Activity Status Breakdown", 11),
                CellSpec.str(1, "", 11), CellSpec.str(2, "", 11), CellSpec.str(3, "", 11),
                CellSpec.str(4, "", 11), CellSpec.str(5, "", 11), CellSpec.str(6, "", 11))));
        merges.add("A7:G7");
        rows.add(new RowSpec(8, 20, List.of(
                CellSpec.str(0, "Status", 3),
                CellSpec.str(1, "Tasks", 3),
                CellSpec.str(2, "Hours", 3),
                CellSpec.str(3, "Share", 3),
                CellSpec.str(4, "Visual Summary", 3))));

        double totalPlan = Math.max(0.01, report.plannedHours());
        String[] stNames = {"Completed", "Partially Completed", "Pending", "Skipped"};
        int[] stCounts = {report.completedCount(), report.partiallyCompletedCount(), report.pendingCount(), report.skippedCount()};
        double[] stHours = {report.completedHours(), report.partiallyCompletedHours(), report.pendingHours(), report.skippedHours()};
        int[] stTextStyles = {13, 17, 4, 18};
        int[] stHourStyles = {14, 19, 5, 20};
        List<String> statusLabels = new ArrayList<>();
        List<Double> statusVals = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            int rowIdx = 9 + i;
            rows.add(new RowSpec(rowIdx, 19, List.of(
                    CellSpec.str(0, stNames[i], stTextStyles[i]),
                    CellSpec.num(1, stCounts[i], 12),
                    CellSpec.num(2, stHours[i], stHourStyles[i]),
                    CellSpec.num(3, stHours[i] / totalPlan, 7),
                    CellSpec.str(4, stCounts[i] + " task(s)", stTextStyles[i]))));
            statusLabels.add(stNames[i]);
            statusVals.add(stHours[i]);
        }

        // Row 14+: Category Allocation Table
        int rowCursor = 14;
        rows.add(new RowSpec(rowCursor, 21, List.of(
                CellSpec.str(0, "Category Time Allocation (Pie Chart Source)", 11),
                CellSpec.str(1, "", 11), CellSpec.str(2, "", 11), CellSpec.str(3, "", 11),
                CellSpec.str(4, "", 11), CellSpec.str(5, "", 11), CellSpec.str(6, "", 11))));
        merges.add("A" + rowCursor + ":G" + rowCursor);
        rowCursor++;
        rows.add(new RowSpec(rowCursor, 20, List.of(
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
                rows.add(new RowSpec(rowCursor, 19, List.of(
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
            rows.add(new RowSpec(rowCursor, 19, List.of(
                    CellSpec.str(0, "No categories recorded", 0),
                    CellSpec.num(1, 0, 12), CellSpec.num(2, 0, 6), CellSpec.num(3, 0, 6),
                    CellSpec.num(4, 0, 6), CellSpec.num(5, 0, 7), CellSpec.num(6, 0, 7))));
            rowCursor++;
        }
        int catEndRow = rowCursor - 1;

        // Trend Table (+1 spacer row)
        rowCursor++;
        rows.add(new RowSpec(rowCursor, 21, List.of(
                CellSpec.str(0, "Productivity Trend Breakdown (Column & Line Graph Source)", 11),
                CellSpec.str(1, "", 11), CellSpec.str(2, "", 11), CellSpec.str(3, "", 11),
                CellSpec.str(4, "", 11), CellSpec.str(5, "", 11), CellSpec.str(6, "", 11))));
        merges.add("A" + rowCursor + ":G" + rowCursor);
        rowCursor++;
        rows.add(new RowSpec(rowCursor, 20, List.of(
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
        List<Double> trendPct = new ArrayList<>();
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
            trendPct.add(pt.completionPercentage() / 100.0);
            rowCursor++;
        }
        int trendEndRow = rowCursor - 1;

        StringBuilder sheet = new StringBuilder();
        sheet.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>");
        sheet.append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">");
        sheet.append("<sheetViews><sheetView showGridLines=\"0\" workbookViewId=\"0\"/></sheetViews>");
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
                "ProductivityReport!$E$" + trendStartRow + ":$E$" + trendEndRow,
                trendLabels, trendPlanned, trendCompleted, trendProductive, trendPct);
    }

    private String buildStylesXml() {
        return """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                  <numFmts count="2">
                    <numFmt numFmtId="164" formatCode="0.00&quot;h&quot;"/>
                    <numFmt numFmtId="165" formatCode="0.0%"/>
                  </numFmts>
                  <fonts count="9">
                    <font><sz val="10"/><color rgb="FF1E293B"/><name val="Calibri"/></font>
                    <font><b/><sz val="14"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>
                    <font><i/><sz val="10"/><color rgb="FF1E40AF"/><name val="Calibri"/></font>
                    <font><b/><sz val="10"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>
                    <font><b/><sz val="11"/><color rgb="FF1E3A8A"/><name val="Calibri"/></font>
                    <font><b/><sz val="11"/><color rgb="FF065F46"/><name val="Calibri"/></font>
                    <font><b/><sz val="11"/><color rgb="FF5B21B6"/><name val="Calibri"/></font>
                    <font><b/><sz val="10"/><color rgb="FF92400E"/><name val="Calibri"/></font>
                    <font><b/><sz val="10"/><color rgb="FF9F1239"/><name val="Calibri"/></font>
                  </fonts>
                  <fills count="11">
                    <fill><patternFill patternType="none"/></fill>
                    <fill><patternFill patternType="gray125"/></fill>
                    <fill><patternFill patternType="solid"><fgColor rgb="FF1E3A8A"/></patternFill></fill>
                    <fill><patternFill patternType="solid"><fgColor rgb="FFDBEAFE"/></patternFill></fill>
                    <fill><patternFill patternType="solid"><fgColor rgb="FF2563EB"/></patternFill></fill>
                    <fill><patternFill patternType="solid"><fgColor rgb="FFEFF6FF"/></patternFill></fill>
                    <fill><patternFill patternType="solid"><fgColor rgb="FFF1F5FF"/></patternFill></fill>
                    <fill><patternFill patternType="solid"><fgColor rgb="FFD1FAE5"/></patternFill></fill>
                    <fill><patternFill patternType="solid"><fgColor rgb="FFEDE9FE"/></patternFill></fill>
                    <fill><patternFill patternType="solid"><fgColor rgb="FFFEF3C7"/></patternFill></fill>
                    <fill><patternFill patternType="solid"><fgColor rgb="FFFEE2E2"/></patternFill></fill>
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
                  <cellXfs count="21">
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
                    <xf numFmtId="0" fontId="5" fillId="7" borderId="1" applyFont="1" applyFill="1" applyBorder="1"/>
                    <xf numFmtId="164" fontId="5" fillId="7" borderId="1" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1"/>
                    <xf numFmtId="0" fontId="6" fillId="8" borderId="1" applyFont="1" applyFill="1" applyBorder="1"/>
                    <xf numFmtId="165" fontId="6" fillId="8" borderId="1" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1"/>
                    <xf numFmtId="0" fontId="7" fillId="9" borderId="1" applyFont="1" applyFill="1" applyBorder="1"/>
                    <xf numFmtId="0" fontId="8" fillId="10" borderId="1" applyFont="1" applyFill="1" applyBorder="1"/>
                    <xf numFmtId="164" fontId="7" fillId="9" borderId="1" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1"/>
                    <xf numFmtId="164" fontId="8" fillId="10" borderId="1" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1"/>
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
                    <xdr:from><xdr:col>8</xdr:col><xdr:colOff>0</xdr:colOff><xdr:row>18</xdr:row><xdr:rowOff>0</xdr:rowOff></xdr:from>
                    <xdr:to><xdr:col>16</xdr:col><xdr:colOff>0</xdr:colOff><xdr:row>34</xdr:row><xdr:rowOff>0</xdr:rowOff></xdr:to>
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
                  <xdr:twoCellAnchor>
                    <xdr:from><xdr:col>8</xdr:col><xdr:colOff>0</xdr:colOff><xdr:row>35</xdr:row><xdr:rowOff>0</xdr:rowOff></xdr:from>
                    <xdr:to><xdr:col>16</xdr:col><xdr:colOff>0</xdr:colOff><xdr:row>50</xdr:row><xdr:rowOff>0</xdr:rowOff></xdr:to>
                    <xdr:graphicFrame macro="">
                      <xdr:nvGraphicFramePr>
                        <xdr:cNvPr id="4" name="CompletionLineChart"/>
                        <xdr:cNvGraphicFramePr/>
                      </xdr:nvGraphicFramePr>
                      <xdr:xfrm><a:off x="0" y="0"/><a:ext cx="0" cy="0"/></xdr:xfrm>
                      <a:graphic>
                        <a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/chart">
                          <c:chart xmlns:c="http://schemas.openxmlformats.org/drawingml/2006/chart" r:id="rId3"/>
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
        sb.append("<c:title><c:tx><c:rich><a:bodyPr/><a:lstStyle/><a:p><a:r><a:rPr lang=\"en-US\" b=\"1\" sz=\"1200\"><a:solidFill><a:srgbClr val=\"1E3A8A\"/></a:solidFill></a:rPr><a:t>")
                .append(xmlEscape(l.pieTitle())).append("</a:t></a:r></a:p></c:rich></c:tx><c:overlay val=\"0\"/></c:title>");
        sb.append("<c:autoTitleDeleted val=\"0\"/>");
        sb.append("<c:plotArea><c:layout/><c:doughnutChart>");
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
        sb.append("<c:firstSliceAng val=\"0\"/><c:holeSize val=\"48\"/>");
        sb.append("</c:doughnutChart>");
        appendGlassChartAreaFill(sb);
        sb.append("</c:plotArea>");
        sb.append("<c:legend><c:legendPos val=\"r\"/><c:overlay val=\"0\"/></c:legend>");
        sb.append("<c:plotVisOnly val=\"1\"/>");
        sb.append("</c:chart>");
        appendGlassChartSpaceFill(sb);
        sb.append("</c:chartSpace>");
        return sb.toString();
    }

    private String buildBarChartXml(SheetLayout l) {
        StringBuilder sb = new StringBuilder();
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>");
        sb.append("<c:chartSpace xmlns:c=\"http://schemas.openxmlformats.org/drawingml/2006/chart\" xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\">");
        sb.append("<c:lang val=\"en-US\"/>");
        sb.append("<c:roundedCorners val=\"1\"/>");
        sb.append("<c:chart>");
        sb.append("<c:title><c:tx><c:rich><a:bodyPr/><a:lstStyle/><a:p><a:r><a:rPr lang=\"en-US\" b=\"1\" sz=\"1200\"><a:solidFill><a:srgbClr val=\"1E3A8A\"/></a:solidFill></a:rPr><a:t>Productivity Trend (Hours)</a:t></a:r></a:p></c:rich></c:tx><c:overlay val=\"0\"/></c:title>");
        sb.append("<c:autoTitleDeleted val=\"0\"/>");
        sb.append("<c:plotArea><c:layout/><c:barChart>");
        sb.append("<c:barDir val=\"col\"/><c:grouping val=\"clustered\"/><c:varyColors val=\"0\"/>");
        appendGradientBarSeries(sb, 0, "Planned Hours", "60A5FA", "2563EB", l.trendCatFormula(), l.trendPlanFormula(), l.trendLabels(), l.trendPlanned());
        appendGradientBarSeries(sb, 1, "Completed Hours", "34D399", "059669", l.trendCatFormula(), l.trendCompFormula(), l.trendLabels(), l.trendCompleted());
        appendGradientBarSeries(sb, 2, "Productive Hours", "A78BFA", "6D28D9", l.trendCatFormula(), l.trendProdFormula(), l.trendLabels(), l.trendProductive());
        sb.append("<c:axId val=\"1001\"/><c:axId val=\"1002\"/>");
        sb.append("</c:barChart>");
        sb.append("<c:catAx><c:axId val=\"1001\"/><c:scaling><c:orientation val=\"minMax\"/></c:scaling><c:delete val=\"0\"/><c:axPos val=\"b\"/><c:crossAx val=\"1002\"/><c:crosses val=\"autoZero\"/></c:catAx>");
        sb.append("<c:valAx><c:axId val=\"1002\"/><c:scaling><c:orientation val=\"minMax\"/></c:scaling><c:delete val=\"0\"/><c:axPos val=\"l\"/><c:majorGridlines/><c:crossAx val=\"1001\"/><c:crosses val=\"autoZero\"/></c:valAx>");
        appendGlassChartAreaFill(sb);
        sb.append("</c:plotArea>");
        sb.append("<c:legend><c:legendPos val=\"b\"/><c:overlay val=\"0\"/></c:legend>");
        sb.append("<c:plotVisOnly val=\"1\"/>");
        sb.append("</c:chart>");
        appendGlassChartSpaceFill(sb);
        sb.append("</c:chartSpace>");
        return sb.toString();
    }

    private String buildTrendLineChartXml(SheetLayout l) {
        StringBuilder sb = new StringBuilder();
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>");
        sb.append("<c:chartSpace xmlns:c=\"http://schemas.openxmlformats.org/drawingml/2006/chart\" xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\">");
        sb.append("<c:lang val=\"en-US\"/>");
        sb.append("<c:roundedCorners val=\"1\"/>");
        sb.append("<c:chart>");
        sb.append("<c:title><c:tx><c:rich><a:bodyPr/><a:lstStyle/><a:p><a:r><a:rPr lang=\"en-US\" b=\"1\" sz=\"1200\"><a:solidFill><a:srgbClr val=\"1E3A8A\"/></a:solidFill></a:rPr><a:t>Completion Rate Trend (%)</a:t></a:r></a:p></c:rich></c:tx><c:overlay val=\"0\"/></c:title>");
        sb.append("<c:autoTitleDeleted val=\"0\"/>");
        sb.append("<c:plotArea><c:layout/><c:areaChart>");
        sb.append("<c:grouping val=\"standard\"/><c:varyColors val=\"0\"/>");
        sb.append("<c:ser><c:idx val=\"0\"/><c:order val=\"0\"/>");
        sb.append("<c:tx><c:v>Completion %</c:v></c:tx>");
        sb.append("<c:spPr><a:gradFill><a:gsLst><a:gs pos=\"0\"><a:srgbClr val=\"818CF8\"><a:alpha val=\"60000\"/></a:srgbClr></a:gs><a:gs pos=\"100000\"><a:srgbClr val=\"38BDF8\"><a:alpha val=\"20000\"/></a:srgbClr></a:gs></a:gsLst><a:lin ang=\"5400000\" scaled=\"1\"/></a:gradFill><a:ln w=\"25400\"><a:solidFill><a:srgbClr val=\"4F46E5\"/></a:solidFill></a:ln></c:spPr>");
        sb.append("<c:cat><c:strRef><c:f>").append(xmlEscape(l.trendCatFormula())).append("</c:f>");
        appendStrCache(sb, l.trendLabels());
        sb.append("</c:strRef></c:cat>");
        sb.append("<c:val><c:numRef><c:f>").append(xmlEscape(l.trendPctFormula())).append("</c:f>");
        appendNumCache(sb, l.trendPct(), "0.0%");
        sb.append("</c:numRef></c:val>");
        sb.append("</c:ser>");
        sb.append("<c:axId val=\"2001\"/><c:axId val=\"2002\"/>");
        sb.append("</c:areaChart>");
        sb.append("<c:catAx><c:axId val=\"2001\"/><c:scaling><c:orientation val=\"minMax\"/></c:scaling><c:delete val=\"0\"/><c:axPos val=\"b\"/><c:crossAx val=\"2002\"/><c:crosses val=\"autoZero\"/></c:catAx>");
        sb.append("<c:valAx><c:axId val=\"2002\"/><c:scaling><c:orientation val=\"minMax\"/><c:max val=\"1\"/><c:min val=\"0\"/></c:scaling><c:delete val=\"0\"/><c:axPos val=\"l\"/><c:majorGridlines/><c:numFmt formatCode=\"0%\" sourceLinked=\"0\"/><c:crossAx val=\"2001\"/><c:crosses val=\"autoZero\"/></c:valAx>");
        appendGlassChartAreaFill(sb);
        sb.append("</c:plotArea>");
        sb.append("<c:legend><c:legendPos val=\"b\"/><c:overlay val=\"0\"/></c:legend>");
        sb.append("<c:plotVisOnly val=\"1\"/>");
        sb.append("</c:chart>");
        appendGlassChartSpaceFill(sb);
        sb.append("</c:chartSpace>");
        return sb.toString();
    }

    private void appendGlassChartSpaceFill(StringBuilder sb) {
        sb.append("<c:spPr><a:gradFill><a:gsLst><a:gs pos=\"0\"><a:srgbClr val=\"F8FAFF\"/></a:gs><a:gs pos=\"100000\"><a:srgbClr val=\"EDE9FE\"/></a:gs></a:gsLst><a:lin ang=\"2700000\" scaled=\"1\"/></a:gradFill><a:ln w=\"12700\"><a:solidFill><a:srgbClr val=\"CBD5E1\"/></a:solidFill></a:ln></c:spPr>");
    }

    private void appendGlassChartAreaFill(StringBuilder sb) {
        sb.append("<c:spPr><a:gradFill><a:gsLst><a:gs pos=\"0\"><a:srgbClr val=\"FFFFFF\"/></a:gs><a:gs pos=\"100000\"><a:srgbClr val=\"EFF6FF\"/></a:gs></a:gsLst><a:lin ang=\"5400000\" scaled=\"1\"/></a:gradFill></c:spPr>");
    }

    private void appendGradientBarSeries(StringBuilder sb, int idx, String seriesName, String topHex, String bottomHex,
                                         String catFormula, String valFormula, List<String> labels, List<Double> values) {
        sb.append("<c:ser><c:idx val=\"").append(idx).append("\"/><c:order val=\"").append(idx).append("\"/>");
        sb.append("<c:tx><c:v>").append(xmlEscape(seriesName)).append("</c:v></c:tx>");
        sb.append("<c:spPr><a:gradFill><a:gsLst><a:gs pos=\"0\"><a:srgbClr val=\"").append(topHex)
                .append("\"/></a:gs><a:gs pos=\"100000\"><a:srgbClr val=\"").append(bottomHex)
                .append("\"/></a:gs></a:gsLst><a:lin ang=\"5400000\" scaled=\"1\"/></a:gradFill></c:spPr>");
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
        appendNumCache(sb, values, "0.00\"h\"");
    }

    private void appendNumCache(StringBuilder sb, List<Double> values, String formatCode) {
        sb.append("<c:numCache><c:formatCode>").append(xmlEscape(formatCode)).append("</c:formatCode><c:ptCount val=\"").append(values.size()).append("\"/>");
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

        // 1: Catalog
        offsets.add(out.size());
        writeAscii(out, "1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n");

        // 2: Pages
        offsets.add(out.size());
        writeAscii(out, "2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n");

        // 3: Page (Fonts, ExtGState transparency, Axial Gradient Shaders)
        offsets.add(out.size());
        writeAscii(out, """
                3 0 obj
                << /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792]
                   /Resources <<
                     /Font << /F1 4 0 R /F2 5 0 R >>
                     /ExtGState << /GSOpaque 6 0 R /GSGlassCard 7 0 R /GSShadow 8 0 R /GSSoftOrb 9 0 R /GSSoftHalo 10 0 R >>
                     /Shading << /ShMeshBg 11 0 R /ShBanner 12 0 R /ShGlassCard 13 0 R /ShGlassSky 14 0 R /ShGlassMint 15 0 R /ShGlassCyan 16 0 R /ShGlassViolet 17 0 R /ShBarBlue 18 0 R /ShBarGreen 19 0 R /ShBarViolet 20 0 R >>
                   >>
                   /Contents 21 0 R >>
                endobj
                """);

        // 4-5: Fonts
        offsets.add(out.size());
        writeAscii(out, "4 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>\nendobj\n");

        offsets.add(out.size());
        writeAscii(out, "5 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold >>\nendobj\n");

        // 6-10: ExtGState alpha objects
        addObj(out, offsets, "6 0 obj\n<< /Type /ExtGState /ca 1.0 /CA 1.0 >>\nendobj\n");
        addObj(out, offsets, "7 0 obj\n<< /Type /ExtGState /ca 0.78 /CA 0.90 >>\nendobj\n");
        addObj(out, offsets, "8 0 obj\n<< /Type /ExtGState /ca 0.12 /CA 0.12 >>\nendobj\n");
        addObj(out, offsets, "9 0 obj\n<< /Type /ExtGState /ca 0.16 /CA 0.16 >>\nendobj\n");
        addObj(out, offsets, "10 0 obj\n<< /Type /ExtGState /ca 0.14 /CA 0.14 >>\nendobj\n");

        // 11-20: Unit Axial Gradient Shaders (Type 2)
        addShaderObj(out, offsets, 11, 0, 1, 1, 0, "0.922 0.953 1.000", "0.945 0.922 1.000"); // ShMeshBg
        addShaderObj(out, offsets, 12, 0, 0.5, 1, 0.5, "0.118 0.251 0.686", "0.055 0.647 0.914"); // ShBanner
        addShaderObj(out, offsets, 13, 0, 1, 0, 0, "1.000 1.000 1.000", "0.945 0.969 1.000"); // ShGlassCard
        addShaderObj(out, offsets, 14, 0, 1, 1, 0, "1.000 1.000 1.000", "0.878 0.933 1.000"); // ShGlassSky
        addShaderObj(out, offsets, 15, 0, 1, 1, 0, "1.000 1.000 1.000", "0.859 0.984 0.922"); // ShGlassMint
        addShaderObj(out, offsets, 16, 0, 1, 1, 0, "1.000 1.000 1.000", "0.851 0.973 0.996"); // ShGlassCyan
        addShaderObj(out, offsets, 17, 0, 1, 1, 0, "1.000 1.000 1.000", "0.925 0.898 1.000"); // ShGlassViolet
        addShaderObj(out, offsets, 18, 0, 0, 0, 1, "0.145 0.388 0.922", "0.376 0.647 0.980"); // ShBarBlue
        addShaderObj(out, offsets, 19, 0, 0, 0, 1, "0.020 0.588 0.412", "0.204 0.827 0.600"); // ShBarGreen
        addShaderObj(out, offsets, 20, 0, 0, 1, 0, "0.310 0.275 0.898", "0.545 0.361 0.965"); // ShBarViolet

        // 21: Page content stream
        offsets.add(out.size());
        writeAscii(out, "21 0 obj\n<< /Length " + streamBytes.length + " >>\nstream\n");
        out.writeBytes(streamBytes);
        writeAscii(out, "endstream\nendobj\n");

        int xrefStart = out.size();
        int totalObjs = offsets.size() + 1;
        writeAscii(out, "xref\n0 " + totalObjs + "\n0000000000 65535 f \n");
        for (int offset : offsets) {
            writeAscii(out, String.format(Locale.US, "%010d 00000 n \n", offset));
        }
        writeAscii(out, "trailer\n<< /Size " + totalObjs + " /Root 1 0 R >>\nstartxref\n" + xrefStart + "\n%%EOF\n");
        return out.toByteArray();
    }

    private void addObj(ByteArrayOutputStream out, List<Integer> offsets, String objDef) {
        offsets.add(out.size());
        writeAscii(out, objDef);
    }

    private void addShaderObj(ByteArrayOutputStream out, List<Integer> offsets, int objNum,
                              double x0, double y0, double x1, double y1, String c0, String c1) {
        offsets.add(out.size());
        writeAscii(out, String.format(Locale.US,
                "%d 0 obj\n<< /ShadingType 2 /ColorSpace /DeviceRGB /Coords [%.2f %.2f %.2f %.2f] /Extend [true true] "
                        + "/Function << /FunctionType 2 /Domain [0 1] /C0 [%s] /C1 [%s] /N 1 >> >>\nendobj\n",
                objNum, x0, y0, x1, y1, c0, c1));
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
            String trendPctFormula,
            List<String> trendLabels,
            List<Double> trendPlanned,
            List<Double> trendCompleted,
            List<Double> trendProductive,
            List<Double> trendPct
    ) {
    }
}
