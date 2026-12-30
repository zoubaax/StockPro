package ma.upf.j2ee.backend.reports;

import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayOutputStream;
import java.io.IOException;

final class ReportWorkbook {
    private ReportWorkbook() {}

    static byte[] render(WarehouseReports.Report report) throws IOException {
        try (var workbook = new XSSFWorkbook(); var output = new ByteArrayOutputStream()) {
            var bold = workbook.createFont();
            bold.setBold(true);
            var heading = workbook.createCellStyle();
            heading.setFont(bold);
            heading.setFillForegroundColor(IndexedColors.LIGHT_CORNFLOWER_BLUE.getIndex());
            heading.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            var dates = workbook.createCellStyle();
            dates.setDataFormat(workbook.createDataFormat().getFormat("yyyy-mm-dd"));
            Sheet summary = workbook.createSheet("Warehouse KPIs");
            header(summary, 0, heading, "Warehouse report", "StockPro");
            text(summary, 1, "Warehouse", report.warehouse());
            text(summary, 2, "Client", report.client());
            text(summary, 3, "Article family", report.family());
            text(summary, 4, "Period (Casablanca)", report.from() + " to " + report.to());
            header(summary, 6, heading, "Indicator", "Value", "Unit", "Definition");
            int row = 7;
            for (var metric : report.metrics()) {
                var cells = text(summary, row++, metric.label(), "", metric.unit(), metric.definition());
                if (metric.value() != null) cells.getCell(1).setCellValue(metric.value().doubleValue());
            }
            summary.setColumnWidth(0, 30 * 256);
            summary.setColumnWidth(1, 27 * 256);
            summary.setColumnWidth(2, 12 * 256);
            summary.setColumnWidth(3, 100 * 256);

            Sheet activity = workbook.createSheet("Daily activity");
            header(activity, 0, heading, "Date (Casablanca)", "Picked lines", "Putaways", "Shipments");
            row = 1;
            for (var day : report.activity()) {
                var cells = activity.createRow(row++);
                var date = cells.createCell(0);
                date.setCellValue(day.date());
                date.setCellStyle(dates);
                cells.createCell(1).setCellValue(day.pickedLines());
                cells.createCell(2).setCellValue(day.putaways());
                cells.createCell(3).setCellValue(day.shipments());
            }
            activity.createFreezePane(0, 1);
            for (int i = 0; i < 4; i++) activity.setColumnWidth(i, 21 * 256);
            workbook.write(output);
            return output.toByteArray();
        }
    }

    private static Row text(Sheet sheet, int index, String... values) {
        var row = sheet.createRow(index);
        for (int i = 0; i < values.length; i++) row.createCell(i).setCellValue(values[i]);
        return row;
    }

    private static void header(Sheet sheet, int row, CellStyle style, String... titles) {
        for (var cell : text(sheet, row, titles)) cell.setCellStyle(style);
    }
}
