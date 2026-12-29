package ma.upf.stockpro.billing;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.format.DateTimeFormatter;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.springframework.stereotype.Component;

@Component
public class InvoicePdf {
    private static final float LEFT = 52, RIGHT = 543;

    public byte[] render(BillingService.InvoiceDetail detail) {
        try (var document = new PDDocument(); var output = new ByteArrayOutputStream()) {
            var page = new PDPage(); document.addPage(page);
            var regular = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            var bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
            try (var c = new PDPageContentStream(document, page)) {
                var invoice = detail.invoice();
                fill(c, 24, 24, 564, 744, 1f, 1f, 1f);
                documentIcon(c, 52, 758);
                text(c, bold, 23, 82, 753, "STOCKPRO");
                text(c, regular, 9, 82, 738, "INVENTORY & LOGISTICS");
                text(c, bold, 24, 410, 752, "INVOICE");
                text(c, regular, 9, 410, 735, "No. " + invoice.id().toString().substring(0, 8).toUpperCase());

                fill(c, 52, 630, 491, 78, 0.96f, 0.97f, 0.98f);
                fill(c, 73, 675, 10, 10, 0.12f, 0.38f, 0.32f);
                label(c, bold, "BILL TO", 68, 685);
                value(c, bold, "Client " + invoice.clientId(), 68, 666);
                label(c, bold, "BILLING PERIOD", 265, 685);
                value(c, regular, invoice.periodStart() + " to " + invoice.periodEnd(), 265, 666);
                label(c, bold, "ISSUED", 68, 648);
                value(c, regular, DateTimeFormatter.ISO_LOCAL_DATE.format(invoice.issuedAt().atZone(java.time.ZoneOffset.UTC)), 68, 632);
                label(c, bold, "DUE DATE", 265, 648);
                value(c, regular, invoice.dueAt().toString(), 265, 632);

                text(c, bold, 9, 68, 600, "DESCRIPTION");
                rightText(c, bold, 9, 526, 600, "AMOUNT (" + invoice.currency() + ")");
                rule(c, 52, 590, 543, 590, 0.75f, 0.79f, 0.84f);
                int y = 568;
                for (var line : detail.lines()) {
                    if (y < 265) break;
                    text(c, regular, 10, 68, y, clip(line.description(), 66));
                    rightText(c, regular, 10, 526, y, money(line.amount()));
                    rule(c, 68, y - 11, 526, y - 11, 0.90f, 0.92f, 0.94f);
                    y -= 30;
                }
                int summaryY = Math.max(215, y - 12);
                fill(c, 52, summaryY - 78, 491, 82, 0.96f, 0.97f, 0.98f);
                coinIcon(c, 70, summaryY - 17);
                label(c, bold, "PAYMENT SUMMARY", 83, summaryY - 16);
                text(c, regular, 10, 68, summaryY - 37, "Paid to date");
                rightText(c, regular, 10, 526, summaryY - 37, money(invoice.paidAmount()) + " " + invoice.currency());
                text(c, regular, 10, 68, summaryY - 52, "Credits");
                rightText(c, regular, 10, 526, summaryY - 52, money(invoice.creditedAmount()) + " " + invoice.currency());
                text(c, bold, 12, 68, summaryY - 69, "BALANCE DUE");
                rightText(c, bold, 12, 526, summaryY - 69,
                        money(invoice.totalAmount().subtract(invoice.paidAmount()).subtract(invoice.creditedAmount())) + " " + invoice.currency());
                rule(c, 52, summaryY - 87, 543, summaryY - 87, 0.12f, 0.38f, 0.32f);
                text(c, bold, 11, 68, summaryY - 104, "TOTAL INVOICE");
                rightText(c, bold, 14, 526, summaryY - 105, money(invoice.totalAmount()) + " " + invoice.currency());
                text(c, regular, 8, 52, 42, "StockPro  |  Thank you for your business");
                rightText(c, regular, 8, 543, 42, "Invoice " + invoice.id().toString().substring(0, 8).toUpperCase());
            }
            document.save(output); return output.toByteArray();
        } catch (IOException failure) { throw new IllegalStateException("Could not render invoice PDF.", failure); }
    }

    private String money(BigDecimal value) { return value.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString(); }
    private String clip(String value, int max) { return value.length() > max ? value.substring(0, max - 1) + "..." : value; }
    private void label(PDPageContentStream c, PDType1Font font, String s, int x, int y) throws IOException { text(c, font, 8, x, y, s); }
    private void value(PDPageContentStream c, PDType1Font font, String s, int x, int y) throws IOException { text(c, font, 10, x, y, s); }
    private void rightText(PDPageContentStream c, PDType1Font f, int size, int right, int y, String s) throws IOException {
        float width = f.getStringWidth(ascii(s)) / 1000 * size; text(c, f, size, Math.round(right - width), y, s);
    }
    private void text(PDPageContentStream c, PDType1Font f, int size, int x, int y, String s) throws IOException {
        c.beginText(); c.setFont(f, size); c.newLineAtOffset(x, y); c.showText(ascii(s)); c.endText();
    }
    private String ascii(String s) { return new String(s.replaceAll("[^\\x20-\\x7E]", "?").getBytes(StandardCharsets.US_ASCII), StandardCharsets.US_ASCII); }
    private void fill(PDPageContentStream c, float x, float y, float w, float h, float r, float g, float b) throws IOException {
        c.setNonStrokingColor(r, g, b); c.addRect(x, y, w, h); c.fill();
    }
    private void rule(PDPageContentStream c, float x1, float y1, float x2, float y2, float r, float g, float b) throws IOException {
        c.setStrokingColor(r, g, b); c.setLineWidth(0.6f); c.moveTo(x1, y1); c.lineTo(x2, y2); c.stroke();
    }
    private void documentIcon(PDPageContentStream c, float x, float y) throws IOException {
        c.setStrokingColor(0.12f, 0.38f, 0.32f); c.setLineWidth(1.5f); c.addRect(x, y - 17, 18, 23); c.stroke();
        c.moveTo(x + 4, y - 1); c.lineTo(x + 14, y - 1); c.moveTo(x + 4, y - 5); c.lineTo(x + 14, y - 5);
        c.moveTo(x + 4, y - 9); c.lineTo(x + 11, y - 9); c.stroke();
    }
    private void coinIcon(PDPageContentStream c, float x, float y) throws IOException {
        c.setStrokingColor(0.12f, 0.38f, 0.32f); c.setLineWidth(1.2f);
        c.addRect(x - 5, y - 5, 10, 10); c.stroke();
        c.setNonStrokingColor(0.12f, 0.38f, 0.32f);
        text(c, new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD), 7, (int)x - 2, (int)y - 2, "$ ");
    }
}
