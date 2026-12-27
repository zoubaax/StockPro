package ma.upf.stockpro.billing;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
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
    public byte[] render(BillingService.InvoiceDetail detail) {
        try (var document = new PDDocument(); var output = new ByteArrayOutputStream()) {
            var page = new PDPage(); document.addPage(page);
            var invoice = detail.invoice();
            try (var content = new PDPageContentStream(document, page)) {
                var regular = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
                var bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
                text(content, bold, 22, 54, 745, "StockPro invoice");
                text(content, regular, 11, 54, 715, "Invoice: " + invoice.id());
                text(content, regular, 11, 54, 698, "Client: " + invoice.clientId());
                text(content, regular, 11, 54, 681, "Billing period: " + invoice.periodStart() + " to " + invoice.periodEnd());
                text(content, regular, 11, 54, 664, "Issued: " + DateTimeFormatter.ISO_INSTANT.format(invoice.issuedAt()));
                text(content, regular, 11, 54, 647, "Due: " + invoice.dueAt());
                text(content, bold, 11, 54, 610, "Description"); text(content, bold, 11, 465, 610, "Amount (" + invoice.currency() + ")");
                int y = 588;
                for (var line : detail.lines()) {
                    String description = line.description().length() > 58 ? line.description().substring(0, 58) : line.description();
                    text(content, regular, 10, 54, y, description);
                    text(content, regular, 10, 465, y, line.amount().toPlainString()); y -= 18;
                    if (y < 100) break;
                }
                text(content, bold, 12, 54, Math.max(y - 20, 75), "Total: " + invoice.totalAmount() + " " + invoice.currency());
                text(content, regular, 10, 54, Math.max(y - 40, 58), "Paid: " + invoice.paidAmount() + " " + invoice.currency() + " · Status: " + invoice.status());
            }
            document.save(output); return output.toByteArray();
        } catch (IOException failure) { throw new IllegalStateException("Could not render invoice PDF.", failure); }
    }
    private void text(PDPageContentStream content, PDType1Font font, int size, int x, int y, String value) throws IOException {
        content.beginText(); content.setFont(font, size); content.newLineAtOffset(x, y);
        content.showText(new String(value.replaceAll("[^\\x20-\\x7E]", "?").getBytes(StandardCharsets.US_ASCII), StandardCharsets.US_ASCII));
        content.endText();
    }
}
