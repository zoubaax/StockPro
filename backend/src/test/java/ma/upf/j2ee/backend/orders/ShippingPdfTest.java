package ma.upf.j2ee.backend.orders;

import com.google.zxing.*;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import ma.upf.j2ee.backend.domain.AdresseLivraison;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.nio.file.*;
import java.time.Instant;
import java.util.List;
import java.util.stream.IntStream;
import static ma.upf.j2ee.backend.orders.ShippingService.*;
import static org.junit.jupiter.api.Assertions.*;

class ShippingPdfTest {
    private ShippingPdf.Manifest sample(int count, boolean shipped) {
        var address = new AdresseLivraison("Société Atlas", "24, avenue des Orangers", "Fès", "30000", "Maroc");
        var tracking = shipped ? new Orders.Tracking("Transport Atlas", "MA-2026-184209",
                Instant.parse("2026-12-24T08:30:00Z")) : null;
        var delivery = new Delivery(1024, "Dépôt de Casablanca", address, "Messagerie",
                List.of(new Parcel(701, 1250), new Parcel(702, 2750)), tracking);
        var items = IntStream.rangeClosed(1, count).mapToObj(i ->
                new ShippingPdf.Item("ART-" + i, "Café torréfié · boîte de 250 g", i)).toList();
        return new ShippingPdf.Manifest(delivery, "Atlas Distribution", items);
    }

    @Test void paginatesAndPreservesAccentsAndQuantities() throws Exception {
        try (var doc = Loader.loadPDF(ShippingPdf.deliveryNote(sample(50, true)))) {
            assertTrue(doc.getNumberOfPages() >= 3);
            var text = new PDFTextStripper().getText(doc);
            assertTrue(text.contains("Société Atlas"));
            assertTrue(text.contains("MA-2026-184209"));
            assertTrue(text.contains("ART-50"));
            assertTrue(text.contains("1275"));
            assertEquals(595, doc.getPage(0).getMediaBox().getWidth(), 1);
        }
    }

    @Test void previewUsesRequestedCarrier() throws Exception {
        try (var doc = Loader.loadPDF(ShippingPdf.deliveryNote(sample(3, false)))) {
            var text = new PDFTextStripper().getText(doc);
            assertTrue(text.contains("Départ à confirmer") && text.contains("Messagerie"));
            assertEquals(1, doc.getNumberOfPages());
            preview(doc, "delivery-note");
        }
    }

    @Test void eachPrintedLabelHasItsOwnReadableQr() throws Exception {
        try (var doc = Loader.loadPDF(ShippingPdf.labels(sample(3, true)))) {
            assertEquals(2, doc.getNumberOfPages());
            var renderer = new PDFRenderer(doc);
            for (int i = 0; i < 2; i++) {
                var size = doc.getPage(i).getMediaBox();
                assertEquals(100, size.getWidth() * 25.4 / 72, 0.01);
                assertEquals(150, size.getHeight() * 25.4 / 72, 0.01);
                var image = renderer.renderImageWithDPI(i, 203);
                int w = image.getWidth(), h = image.getHeight();
                var pixels = new RGBLuminanceSource(w, h, image.getRGB(0, 0, w, h, null, 0, w));
                var qr = new QRCodeReader().decode(new BinaryBitmap(new HybridBinarizer(pixels)));
                assertEquals("SP-1024-" + (701 + i), qr.getText());
            }
            preview(doc, "label");
        }
    }

    private void preview(PDDocument doc, String name) throws Exception {
        var target = Path.of("target", "pdf-preview");
        Files.createDirectories(target);
        ImageIO.write(new PDFRenderer(doc).renderImageWithDPI(0, 96), "png", target.resolve(name + ".png").toFile());
    }
}
