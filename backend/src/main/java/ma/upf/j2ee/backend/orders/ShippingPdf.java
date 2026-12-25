package ma.upf.j2ee.backend.orders;

import com.google.zxing.*;
import com.google.zxing.qrcode.QRCodeWriter;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.pdmodel.graphics.state.RenderingMode;

import java.awt.Color;
import java.awt.Font;
import java.awt.font.FontRenderContext;
import java.awt.font.TextLayout;
import java.awt.image.BufferedImage;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import ma.upf.j2ee.backend.catalog.CatalogException;
import java.io.*;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import static ma.upf.j2ee.backend.orders.ShippingService.*;

public final class ShippingPdf {
    public record Item(String reference, String name, int quantity) {}
    public record Manifest(Delivery delivery, String client, List<Item> items) {}

    private static final Color INK = new Color(0x152F2A);
    private static final Color GREEN = new Color(0x124D40);
    private static final Color PALE = new Color(0xEAF3EF);
    private static final Color RULE = new Color(0xCCDCD5);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")
            .withZone(ZoneId.of("Africa/Casablanca"));
    private static final float MM = 72f / 25.4f;
    private static final PDRectangle LABEL = new PDRectangle(100 * MM, 150 * MM);

    private final PDDocument pdf;
    private final PDType0Font font;
    private final Delivery order;
    private PDPageContentStream out;
    private float height;

    private ShippingPdf(PDDocument pdf, Delivery order) throws IOException {
        this.pdf = pdf;
        this.order = order;
        try (var input = PDDocument.class.getResourceAsStream("/org/apache/pdfbox/resources/ttf/LiberationSans-Regular.ttf")) {
            font = PDType0Font.load(pdf, Objects.requireNonNull(input));
        }
        pdf.getDocumentInformation().setAuthor("StockPro");
    }

    static byte[] deliveryNote(Manifest data) throws IOException {
        try (var pdf = new PDDocument()) {
            var renderer = new ShippingPdf(pdf, data.delivery());
            pdf.getDocumentInformation().setTitle("Bon de livraison BL-" + data.delivery().orderId());
            renderer.note(data);
            return renderer.bytes();
        }
    }

    static byte[] labels(Manifest data) throws IOException {
        try (var pdf = new PDDocument()) {
            var renderer = new ShippingPdf(pdf, data.delivery());
            pdf.getDocumentInformation().setTitle("Étiquettes colis - " + data.delivery().orderId());
            var parcels = data.delivery().parcels();
            for (int i = 0; i < parcels.size(); i++) renderer.label(parcels.get(i), i + 1);
            return renderer.bytes();
        }
    }

    private byte[] bytes() throws IOException {
        out.close();
        var result = new ByteArrayOutputStream();
        pdf.save(result);
        return result.toByteArray();
    }

    private void page(PDRectangle size) throws IOException {
        if (out != null) out.close();
        var page = new PDPage(size);
        pdf.addPage(page);
        height = size.getHeight();
        out = new PDPageContentStream(pdf, page);
    }

    private String carrier() {
        return order.shipment() == null ? order.requestedCarrier() : order.shipment().carrier();
    }

    private String departure() {
        return order.shipment() == null ? "Départ à confirmer" : "Départ le " + DATE.format(order.shipment().departedAt()) + " (Casablanca)";
    }

    private String destination() {
        var a = order.address();
        return a.destinataire() + "\n" + a.rue() + "\n" + a.codePostal() + " " + a.ville() + "\n" + a.pays();
    }

    private void note(Manifest data) throws IOException {
        noteHeader();
        text("CLIENT  /  ENTREPÔT", 38, 126, 9, GREEN, true);
        text("LIVRER À", 312, 126, 9, GREEN, true);
        block(data.client() + "\n" + order.warehouse(), 38, 136, 240, 109, 12);
        block(destination(), 312, 136, 245, 109, 12);
        rect(38, 254, 519, 84, PALE);
        text("TRANSPORTEUR", 50, 273, 9, GREEN, true);
        text("SUIVI", 312, 273, 9, GREEN, true);
        block(carrier(), 50, 280, 242, 51, 11);
        block(order.shipment() == null ? "En attente du départ" : order.shipment().trackingNumber(),
                312, 280, 232, 51, 11);
        float top = tableHeader(356);
        long total = 0;
        for (var item : data.items()) {
            var refs = wrap(item.reference(), 130, 10);
            var names = wrap(item.name(), 275, 10);
            float rowHeight = 17 + Math.max(refs.size(), names.size()) * 13;
            if (top + rowHeight > 773) {
                noteHeader();
                top = tableHeader(115);
            }
            lines(refs, 48, top + 9, 10);
            lines(names, 195, top + 9, 10);
            right(Integer.toString(item.quantity()), 546, top + 19, 10, INK);
            top += rowHeight;
            rect(38, top, 519, 0.6f, RULE);
            total += item.quantity();
        }
        if (top + 145 > 779) {
            noteHeader();
            top = 115;
        }
        text(order.parcels().size() + " colis", 48, top + 26, 12, GREEN, true);
        right("Total unités   " + total, 546, top + 26, 12, GREEN);
        rect(38, top + 44, 519, 1, GREEN);
        text("DATE ET SIGNATURE DU DESTINATAIRE", 38, top + 69, 9, GREEN, true);
        text("RÉSERVES À LA LIVRAISON", 312, top + 69, 9, GREEN, true);
        rect(38, top + 138, 240, 0.7f, RULE);
        rect(312, top + 138, 245, 0.7f, RULE);
    }

    private void noteHeader() throws IOException {
        page(PDRectangle.A4);
        rect(38, 35, 6, 52, new Color(0xE75B31));
        text("StockPro", 55, 52, 14, GREEN, true);
        text("Bon de livraison", 54, 83, 25, INK, true);
        right("BL-" + order.orderId(), 557, 52, 15, GREEN);
        right(departure(), 557, 81, 10, INK);
        rect(38, 101, 519, 1, RULE);
        rect(38, 794, 519, 1, RULE);
        text("StockPro   /   Commande " + order.orderId(), 38, 813, 9, GREEN, true);
        right("Page " + pdf.getNumberOfPages(), 557, 813, 9, GREEN);
    }

    private float tableHeader(float y) throws IOException {
        rect(38, y, 519, 29, GREEN);
        text("RÉFÉRENCE", 48, y + 18, 9, Color.WHITE, true);
        text("DÉSIGNATION", 195, y + 18, 9, Color.WHITE, true);
        right("QUANTITÉ", 546, y + 18, 9, Color.WHITE);
        return y + 29;
    }

    private void label(Parcel parcel, int index) throws IOException {
        page(LABEL);
        text("StockPro", 15, 28, 15, INK, true);
        right("COLIS  " + index + " / " + order.parcels().size(), 268, 28, 12, INK);
        rect(15, 38, 253, 2, INK);
        text("DESTINATAIRE", 15, 56, 9, INK, true);
        block(destination(), 15, 62, 253, 129, 15);
        rect(15, 197, 253, 1, INK);
        text("DÉPÔT  /  TRANSPORTEUR", 15, 213, 9, INK, true);
        block(order.warehouse() + "\n" + carrier(), 15, 218, 253, 49, 11);
        text("SUIVI", 15, 282, 9, INK, true);
        block(order.shipment() == null ? "Départ à confirmer" : order.shipment().trackingNumber(),
                15, 286, 253, 35, 12);
        rect(15, 325, 253, 1, INK);
        text("Commande " + order.orderId(), 15, 348, 10, INK, true);
        block("Colis " + parcel.id(), 15, 355, 163, 20, 15);
        text(parcel.grams() + " g", 15, 398, 12, INK, true);
        qr("SP-" + order.orderId() + "-" + parcel.id(), 185, 330, 84);
    }

    private void qr(String code, float x, float top, float side) throws IOException {
        try {
            var matrix = new QRCodeWriter().encode(code, BarcodeFormat.QR_CODE, 1, 1);
            float step = side / matrix.getWidth();
            out.setNonStrokingColor(Color.BLACK);
            for (int y = 0; y < matrix.getHeight(); y++) {
                for (int i = 0; i < matrix.getWidth(); i++) {
                    if (matrix.get(i, y)) out.addRect(x + i * step, height - top - (y + 1) * step, step, step);
                }
            }
            out.fill();
        } catch (WriterException e) {
            throw new IOException("Cannot encode parcel identifier", e);
        }
    }

    private void rect(float x, float top, float width, float h, Color color) throws IOException {
        out.setNonStrokingColor(color);
        out.addRect(x, height - top - h, width, h);
        out.fill();
    }

    private void right(String value, float x, float y, float size, Color color) throws IOException {
        text(value, x - width(value, size), y, size, color, true);
    }

    private void text(String value, float x, float y, float size, Color color, boolean bold) throws IOException {
        out.setNonStrokingColor(color);
        if (!encodable(value)) {
            shapedText(value, x, y, size, color);
            return;
        }
        out.setStrokingColor(color);
        out.setLineWidth(size * 0.032f);
        out.beginText();
        out.setFont(font, size);
        out.setRenderingMode(bold ? RenderingMode.FILL_STROKE : RenderingMode.FILL);
        out.newLineAtOffset(x, height - y);
        out.showText(value);
        out.endText();
    }

    private boolean encodable(String value) throws IOException {
        try {
            font.encode(value);
            return true;
        } catch (IllegalArgumentException unsupported) {
            return false;
        }
    }

    // Let Java shape right-to-left and other scripts missing from PDFBox’s bundled Latin font.
    private static final Font FALLBACK = new Font(Font.SANS_SERIF, Font.PLAIN, 100);
    private static final FontRenderContext METRICS = new FontRenderContext(null, true, true);

    private void shapedText(String value, float x, float y, float size, Color color) throws IOException {
        if (FALLBACK.canDisplayUpTo(value) >= 0) {
            throw new CatalogException(422, "A server font is missing for this address or item. Contact support.");
        }
        float scale = 4;
        var layout = new TextLayout(value, FALLBACK.deriveFont(size * scale), METRICS);
        int w = (int) Math.ceil(layout.getAdvance()) + 4;
        int h = (int) Math.ceil(layout.getAscent() + layout.getDescent()) + 4;
        var image = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        var g = image.createGraphics();
        try {
            g.setColor(color);
            layout.draw(g, 2, 2 + layout.getAscent());
        } finally {
            g.dispose();
        }
        out.drawImage(LosslessFactory.createFromImage(pdf, image), x, height - y - (h - 2 - layout.getAscent()) / scale,
                w / scale, h / scale);
    }

    private float width(String value, float size) throws IOException {
        if (encodable(value)) return font.getStringWidth(value) * size / 1000;
        return (float) FALLBACK.getStringBounds(value, METRICS).getWidth() * size / 100;
    }

    private void lines(List<String> lines, float x, float top, float size) throws IOException {
        for (String line : lines) {
            text(line, x, top + size, size, INK, false);
            top += size * 1.3f;
        }
    }

    private void block(String value, float x, float top, float w, float h, float size) throws IOException {
        var lines = wrap(value, w, size);
        while (lines.size() * size * 1.3f > h && size > 4) {
            size -= 0.5f;
            lines = wrap(value, w, size);
        }
        if (lines.size() * size * 1.3f > h) throw new CatalogException(422, "Text is too long for printing.");
        lines(lines, x, top, size);
    }

    private List<String> wrap(String value, float max, float size) throws IOException {
        var result = new ArrayList<String>();
        for (String paragraph : value.split("\n")) {
            String rest = paragraph.replaceAll("[\\p{Cntrl}\\s]+", " ").strip();
            while (!rest.isEmpty()) {
                int end = 0, space = -1;
                float used = 0;
                while (end < rest.length()) {
                    int next = rest.offsetByCodePoints(end, 1);
                    used += width(rest.substring(end, next), size);
                    if (used > max && end > 0) break;
                    if (rest.charAt(end) == ' ') space = end;
                    end = next;
                }
                if (end < rest.length() && space > 0) end = space;
                result.add(rest.substring(0, end));
                rest = rest.substring(end).stripLeading();
            }
        }
        return result;
    }
}
