package ma.upf.j2ee.backend.catalog;

import org.apache.pdfbox.Loader;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Locale;

final class DocumentContent {
    static final int MAX_BYTES = 10 * 1024 * 1024;
    private static final long MAX_PIXELS = 20_000_000;

    private DocumentContent() {}

    static String validate(String name, String declared, byte[] data) {
        if (data.length > MAX_BYTES) throw new CatalogException(413, "Maximum file size is 10 MiB.");
        if (name == null || name.isBlank() || name.length() > 255 || name.contains("/") || name.contains("\\")
                || name.chars().anyMatch(Character::isISOControl)) {
            throw new CatalogException(400, "Invalid file name.");
        }
        String file = name.toLowerCase(Locale.ROOT);
        try {
            if ("application/pdf".equals(declared) && file.endsWith(".pdf") && data.length > 5
                    && Arrays.equals(Arrays.copyOf(data, 5), "%PDF-".getBytes(StandardCharsets.US_ASCII))) {
                try (var pdf = Loader.loadPDF(data)) {
                    if (pdf.getNumberOfPages() > 0) return declared;
                }
            } else if (("image/png".equals(declared) && file.endsWith(".png"))
                    || ("image/jpeg".equals(declared) && (file.endsWith(".jpg") || file.endsWith(".jpeg")))) {
                try (var stream = new MemoryCacheImageInputStream(new ByteArrayInputStream(data))) {
                    var readers = ImageIO.getImageReaders(stream);
                    if (!readers.hasNext()) throw invalid();
                    var reader = readers.next();
                    try {
                        reader.setInput(stream);
                        long pixels = (long) reader.getWidth(0) * reader.getHeight(0);
                        if (pixels > 0 && pixels <= MAX_PIXELS && declared.equalsIgnoreCase("image/" + reader.getFormatName())
                                && reader.read(0) != null) return declared;
                    } finally {
                        reader.dispose();
                    }
                }
            }
        } catch (IOException | IllegalArgumentException ex) {
            throw invalid();
        }
        throw invalid();
    }

    private static CatalogException invalid() {
        return new CatalogException(415, "Choose a valid PDF, JPEG or PNG matching the declared type.");
    }
}
