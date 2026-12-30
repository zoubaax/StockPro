package ma.upf.j2ee.backend.reports;

import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType0Font;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.RoundingMode;
import java.util.Objects;

final class ReportPdf {
    private static final Color INK = new Color(0x172333);
    private static final Color MUTED = new Color(0x465667);
    private static final Color LINE = new Color(0xD7DFE7);
    private static final Color ACCENT = new Color(0x9C421C);
    private static final Color PALE = new Color(0xF4F7F9);
    private static final Color[] SERIES = {new Color(0x215EAB), new Color(0x087966), ACCENT};

    private final PDPageContentStream out;
    private final PDType0Font font;

    private ReportPdf(PDPageContentStream out, PDType0Font font) {
        this.out = out;
        this.font = font;
    }

    static byte[] render(WarehouseReports.Report report) throws IOException {
        try (var pdf = new PDDocument(); var bytes = new ByteArrayOutputStream();
             var typeface = PDDocument.class.getResourceAsStream("/org/apache/pdfbox/resources/ttf/LiberationSans-Regular.ttf")) {
            pdf.getDocumentInformation().setAuthor("StockPro");
            pdf.getDocumentInformation().setTitle("StockPro Warehouse Report");
            var page = new PDPage(PDRectangle.A4);
            pdf.addPage(page);
            var font = PDType0Font.load(pdf, Objects.requireNonNull(typeface));
            try (var stream = new PDPageContentStream(pdf, page)) {
                new ReportPdf(stream, font).draw(report);
            }
            pdf.save(bytes);
            return bytes.toByteArray();
        }
    }

    private void draw(WarehouseReports.Report report) throws IOException {
        text("STOCKPRO", 42, 795, 13, ACCENT, 510);
        text("Warehouse report", 42, 757, 30, INK, 510);
        text(report.from() + " to " + report.to() + "  |  Casablanca", 42, 733, 11, MUTED, 510);
        text("Warehouse  " + report.warehouse(), 42, 711, 10, MUTED, 510);
        text("Client  " + report.client() + "  |  Family  " + report.family(), 42, 695, 10, MUTED, 510);
        for (int i = 0; i < report.metrics().size(); i++) {
            var metric = report.metrics().get(i);
            float y = 656 - 55 * i;
            if (i % 2 == 0) rect(42, y - 33, 511, 51, PALE);
            text(metric.label(), 53, y, 13, INK, 330);
            String value = metric.value() == null ? "Unavailable"
                    : metric.value().setScale(2, RoundingMode.HALF_UP).toPlainString() + " " + metric.unit();
            text(value, 425, y, 12, INK, 116);
            text(metric.definition(), 53, y - 17, 9, MUTED, 480);
        }
        text("Daily warehouse activity", 42, 307, 18, INK, 510);
        chart(report);
        text("StockPro  |  Warehouse reporting", 42, 40, 9, MUTED, 510);
    }

    private void chart(WarehouseReports.Report report) throws IOException {
        var activity = report.activity();
        if (activity.isEmpty()) {
            text("No activity recorded during this period.", 42, 279, 11, MUTED, 510);
            return;
        }
        String[] labels = {"Picked lines", "Putaways", "Shipments"};
        for (int i = 0; i < labels.length; i++) {
            rect(43 + i * 112, 282, 8, 8, SERIES[i]);
            text(labels[i], 56 + i * 112, 282, 10, MUTED, 100);
        }
        float bottom = 112;
        float height = 145;
        long max = Math.max(1, activity.stream().mapToLong(day ->
                Math.max(day.pickedLines(), Math.max(day.putaways(), day.shipments()))).max().orElse(0));
        rect(72, bottom, 480, 1, LINE);
        rect(72, bottom + height, 480, 1, LINE);
        text(Long.toString(max), 42, bottom + height - 3, 9, MUTED, 28);
        text("0", 42, bottom - 3, 9, MUTED, 28);
        long days = java.time.temporal.ChronoUnit.DAYS.between(report.from(), report.to()) + 1;
        float step = 480f / days;
        float width = Math.min(16, step / 4);
        for (var day : activity) {
            float x = 72 + (java.time.temporal.ChronoUnit.DAYS.between(report.from(), day.date()) + .5f) * step;
            long[] values = {day.pickedLines(), day.putaways(), day.shipments()};
            for (int i = 0; i < values.length; i++) {
                if (values[i] > 0) rect(x + (i - 1.5f) * width, bottom, width, height * values[i] / max, SERIES[i]);
            }
        }
        text(report.from().toString(), 72, 95, 9, MUTED, 90);
        if (days > 1) text(report.to().toString(), 497, 95, 9, MUTED, 65);
    }

    private void rect(float x, float y, float width, float height, Color color) throws IOException {
        out.setNonStrokingColor(color);
        out.addRect(x, y, width, height);
        out.fill();
    }

    private void text(String value, float x, float y, float size, Color color, float width) throws IOException {
        var line = new StringBuilder();
        float used = 0;
        for (int code : value.codePoints().toArray()) {
            String character = Character.isISOControl(code) ? " " : Character.toString(code);
            float advance;
            try {
                advance = font.getStringWidth(character) * size / 1000;
            } catch (IllegalArgumentException unsupported) {
                character = "?";
                advance = font.getStringWidth(character) * size / 1000;
            }
            if (used + advance > width - size) {
                line.append("...");
                break;
            }
            line.append(character);
            used += advance;
        }
        out.beginText();
        out.setFont(font, size);
        out.setNonStrokingColor(color);
        out.newLineAtOffset(x, y);
        out.showText(line.toString());
        out.endText();
    }
}
