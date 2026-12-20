package ua.uateacher.integration.pdf;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.function.Consumer;
import javax.imageio.ImageIO;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Component;

/** PDF text layer and page rendering with PDFBox (S-04.2). Pure: no storage, no AI. */
@Component
public class PdfParser {
    /** Thrown for files that are not readable PDFs (corrupt, encrypted with a password, not a PDF). */
    public static class InvalidPdfException extends RuntimeException {
        public InvalidPdfException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    public record RawPage(int page, String text, byte[] png) {}

    public int pageCount(byte[] pdf) {
        try (PDDocument doc = load(pdf)) {
            return doc.getNumberOfPages();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Calls {@code sink} for each page in order (1-based), so pages need not all be held in memory. */
    public void parse(byte[] pdf, int dpi, Consumer<RawPage> sink) {
        try (PDDocument doc = load(pdf)) {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            stripper.setLineSeparator("\n");
            PDFRenderer renderer = new PDFRenderer(doc);
            for (int i = 0; i < doc.getNumberOfPages(); i++) {
                stripper.setStartPage(i + 1);
                stripper.setEndPage(i + 1);
                String text = stripper.getText(doc).replace("\r", "").strip();
                BufferedImage image = renderer.renderImageWithDPI(i, dpi, ImageType.RGB);
                ByteArrayOutputStream png = new ByteArrayOutputStream();
                ImageIO.write(image, "png", png);
                sink.accept(new RawPage(i + 1, text, png.toByteArray()));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static PDDocument load(byte[] pdf) {
        try {
            return Loader.loadPDF(pdf);
        } catch (IOException e) {
            throw new InvalidPdfException("Not a readable PDF: " + e.getMessage(), e);
        }
    }

    /** Cheap check before storing an upload. */
    public static boolean looksLikePdf(byte[] bytes) {
        return bytes.length > 5
                && bytes[0] == '%'
                && bytes[1] == 'P'
                && bytes[2] == 'D'
                && bytes[3] == 'F'
                && bytes[4] == '-';
    }
}
