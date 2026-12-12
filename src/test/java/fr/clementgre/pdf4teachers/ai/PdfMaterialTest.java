package fr.clementgre.pdf4teachers.ai;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PdfMaterialTest {
    
    @Test
    void extractsTextFromDigitalPdf(@TempDir Path dir) throws Exception {
        File f = pdfWithText(dir, "Exercice 1 [4]");
        assertTrue(PdfMaterial.answerKeyText(f).contains("Exercice 1 [4]"));
    }
    
    @Test
    void rejectsPdfWithoutText(@TempDir Path dir) throws Exception {
        File f = blankPdf(dir, 1);
        assertThrows(IOException.class, () -> PdfMaterial.answerKeyText(f));
    }
    
    @Test
    void rendersOneJpegPerPage(@TempDir Path dir) throws Exception {
        List<byte[]> pages = PdfMaterial.renderPages(blankPdf(dir, 2));
        assertEquals(2, pages.size());
        assertEquals((byte) 0xFF, pages.get(0)[0]);
        assertEquals((byte) 0xD8, pages.get(0)[1]);
    }
    
    private static File blankPdf(Path dir, int pages) throws IOException {
        File file = dir.resolve("blank.pdf").toFile();
        try(PDDocument doc = new PDDocument()){
            for(int i = 0; i < pages; i++) doc.addPage(new PDPage());
            doc.save(file);
        }
        return file;
    }
    
    private static File pdfWithText(Path dir, String text) throws IOException {
        File file = dir.resolve("text.pdf").toFile();
        try(PDDocument doc = new PDDocument()){
            PDPage page = new PDPage();
            doc.addPage(page);
            try(PDPageContentStream content = new PDPageContentStream(doc, page)){
                content.beginText();
                content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                content.newLineAtOffset(50, 700);
                content.showText(text);
                content.endText();
            }
            doc.save(file);
        }
        return file;
    }
}
