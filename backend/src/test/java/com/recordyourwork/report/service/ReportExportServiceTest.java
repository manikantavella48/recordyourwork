package com.recordyourwork.report.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.recordyourwork.report.dto.ProductivityReportResponse;
import com.recordyourwork.report.dto.ProductivityReportResponse.CategoryAllocationDto;
import com.recordyourwork.report.dto.ProductivityReportResponse.PeriodComparisonDto;
import com.recordyourwork.report.dto.ProductivityReportResponse.TrendPointDto;
import com.recordyourwork.report.dto.ReportPeriod;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.Test;

class ReportExportServiceTest {

    private final ReportExportService exportService = new ReportExportService();

    private ProductivityReportResponse sampleReport() {
        return new ProductivityReportResponse(
                ReportPeriod.MONTHLY,
                "January 2027",
                "Asia/Kolkata",
                LocalDate.of(2027, 1, 1),
                LocalDate.of(2027, 1, 31),
                12, 8, 2, 1, 1,
                24.0, 16.0, 3.0, 2.5, 2.5, 17.5, 72.9,
                List.of(
                        new CategoryAllocationDto("Work & Engineering", "#2563EB", 7, 14.0, 10.0, 11.0, 78.6),
                        new CategoryAllocationDto("Study & Research", "#0EA5E9", 3, 6.0, 4.0, 4.5, 75.0),
                        new CategoryAllocationDto("Health & Fitness", "#10B981", 2, 4.0, 2.0, 2.0, 50.0)
                ),
                List.of(
                        new TrendPointDto("Week 1", LocalDate.of(2027, 1, 1), LocalDate.of(2027, 1, 7), 6.0, 4.0, 4.5, 75.0),
                        new TrendPointDto("Week 2", LocalDate.of(2027, 1, 8), LocalDate.of(2027, 1, 14), 8.0, 6.0, 6.5, 81.3),
                        new TrendPointDto("Week 3", LocalDate.of(2027, 1, 15), LocalDate.of(2027, 1, 21), 5.0, 3.0, 3.5, 70.0),
                        new TrendPointDto("Week 4", LocalDate.of(2027, 1, 22), LocalDate.of(2027, 1, 31), 5.0, 3.0, 3.0, 60.0)
                ),
                new PeriodComparisonDto("December 2026", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31),
                        62.0, 10.9, 20.0, 12.0, 4.0)
        );
    }

    @Test
    void excelExportContainsValidXmlStylesPieChartAndColumnGraph() throws Exception {
        byte[] xlsx = exportService.exportExcelXlsx(sampleReport());
        assertEquals('P', (char) xlsx[0]);
        assertEquals('K', (char) xlsx[1]);

        Map<String, byte[]> entries = new HashMap<>();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(xlsx))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                entries.put(entry.getName(), zis.readAllBytes());
            }
        }

        assertTrue(entries.containsKey("xl/styles.xml"));
        assertTrue(entries.containsKey("xl/drawings/drawing1.xml"));
        assertTrue(entries.containsKey("xl/charts/chart1.xml"));
        assertTrue(entries.containsKey("xl/charts/chart2.xml"));
        assertTrue(entries.containsKey("xl/worksheets/sheet1.xml"));

        DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
        dbf.setNamespaceAware(true);
        for (var e : entries.entrySet()) {
            if (e.getKey().endsWith(".xml") || e.getKey().endsWith(".rels")) {
                dbf.newDocumentBuilder().parse(new ByteArrayInputStream(e.getValue()));
            }
        }

        String pieChartXml = new String(entries.get("xl/charts/chart1.xml"), StandardCharsets.UTF_8);
        assertTrue(pieChartXml.contains("<c:pieChart>"));
        assertTrue(pieChartXml.contains("Work &amp; Engineering"));

        String barChartXml = new String(entries.get("xl/charts/chart2.xml"), StandardCharsets.UTF_8);
        assertTrue(barChartXml.contains("<c:barChart>"));
        assertTrue(barChartXml.contains("Productivity Trend (Hours)"));
    }

    @Test
    void pdfAndCsvExportsRenderRichVectorChartsAndStructuredData() {
        ProductivityReportResponse report = sampleReport();

        byte[] pdf = exportService.exportPdf(report);
        String pdfText = new String(pdf, StandardCharsets.US_ASCII);
        assertTrue(pdfText.startsWith("%PDF-1.4\n"));
        assertTrue(pdfText.contains("/F2"));
        assertTrue(pdfText.contains("Time Allocation Pie Chart"));
        assertTrue(pdfText.contains("Productivity Trend Graph"));
        assertTrue(pdfText.contains(" c\n")); // Vector Bezier curves for pie slices
        assertTrue(pdfText.contains("%%EOF"));

        String csv = new String(exportService.exportCsv(report), StandardCharsets.UTF_8);
        assertTrue(csv.contains("Summary"));
        assertTrue(csv.contains("Comparison"));
        assertTrue(csv.contains("Status"));
        assertTrue(csv.contains("Category"));
        assertTrue(csv.contains("Trend"));
        assertTrue(csv.contains("VisualGraph"));
    }
}
