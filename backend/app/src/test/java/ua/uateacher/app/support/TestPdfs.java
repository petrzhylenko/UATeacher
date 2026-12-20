package ua.uateacher.app.support;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.List;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType0Font;

/** Synthetic Ukrainian PDFs for tests (no real textbook content is ever committed, D-58). */
public final class TestPdfs {
    private TestPdfs() {}

    /** One page per entry; each entry is the page's lines. An empty list makes a page without text. */
    public static byte[] pdf(List<List<String>> pages) {
        try (PDDocument doc = new PDDocument();
                InputStream font = TestPdfs.class.getResourceAsStream("/fonts/NotoSans-Regular.ttf")) {
            PDType0Font f = PDType0Font.load(doc, font);
            for (List<String> lines : pages) {
                PDPage page = new PDPage(PDRectangle.A5);
                doc.addPage(page);
                try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                    if (lines.isEmpty()) {
                        cs.addRect(50, 300, 200, 100); // a "picture"
                        cs.fill();
                        continue;
                    }
                    cs.beginText();
                    cs.setFont(f, 10);
                    cs.setLeading(14);
                    cs.newLineAtOffset(30, 560);
                    for (String line : lines) {
                        cs.showText(line);
                        cs.newLine();
                    }
                    cs.endText();
                }
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            doc.save(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
