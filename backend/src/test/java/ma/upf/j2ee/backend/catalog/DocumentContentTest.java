package ma.upf.j2ee.backend.catalog;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.junit.jupiter.api.Test;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

import static org.junit.jupiter.api.Assertions.*;

class DocumentContentTest {
    @Test
    void acceptsValidPdfAndImages() throws IOException {
        try (var document = new PDDocument(); var out = new ByteArrayOutputStream()) {
            document.addPage(new PDPage());
            document.save(out);
            assertEquals("application/pdf", DocumentContent.validate("proof.pdf", "application/pdf", out.toByteArray()));
        }
        for (String format : new String[]{"png", "jpeg"}) {
            var out = new ByteArrayOutputStream();
            ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), format, out);
            String mime = "image/" + format;
            assertEquals(mime, DocumentContent.validate("proof." + format, mime, out.toByteArray()));
            assertThrows(CatalogException.class, () -> DocumentContent.validate("proof.pdf", "application/pdf", out.toByteArray()));
        }
    }

    @Test
    void rejectsUnsafeNamesTruncatedContentAndExcessBytes() {
        assertEquals(400, assertThrows(CatalogException.class,
                () -> DocumentContent.validate("../file.png", "image/png", new byte[1])).status());
        assertEquals(415, assertThrows(CatalogException.class,
                () -> DocumentContent.validate("x.pdf", "application/pdf", "%PDF-1.7".getBytes())).status());
        assertEquals(413, assertThrows(CatalogException.class,
                () -> DocumentContent.validate("x.png", "image/png", new byte[DocumentContent.MAX_BYTES + 1])).status());
    }
}
