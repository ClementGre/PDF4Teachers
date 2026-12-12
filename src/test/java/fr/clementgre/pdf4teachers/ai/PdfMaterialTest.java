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
    
    @Test
    void rendersEveryPageWithTheSameLongSide(@TempDir Path dir) throws Exception {
        File file = dir.resolve("mixed.pdf").toFile();
        try(PDDocument doc = new PDDocument()){
            doc.addPage(new PDPage(new org.apache.pdfbox.pdmodel.common.PDRectangle(1190.4f, 841.4f))); // A3 landscape
            doc.addPage(new PDPage(org.apache.pdfbox.pdmodel.common.PDRectangle.A4));
            doc.save(file);
        }
        List<byte[]> pages = PdfMaterial.renderPages(file);
        for(byte[] page : pages){
            java.awt.image.BufferedImage image = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(page));
            assertEquals(2480, Math.max(image.getWidth(), image.getHeight()), 2);
        }
    }
    
    @Test
    void closeUpTakesHalfALandscapePageAndAllOfAPortraitOne(@TempDir Path dir) throws Exception {
        File file = dir.resolve("mixed.pdf").toFile();
        try(PDDocument doc = new PDDocument()){
            doc.addPage(new PDPage(new org.apache.pdfbox.pdmodel.common.PDRectangle(1190.4f, 841.4f))); // A3 landscape
            doc.addPage(new PDPage(org.apache.pdfbox.pdmodel.common.PDRectangle.A4));
            doc.save(file);
        }
        java.awt.image.BufferedImage a3 = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(
                PdfMaterial.renderCloseUp(file, new GradingResponse.Position(0, 0.6, 0.3, Double.NaN))));
        assertEquals(2480, a3.getWidth(), 3);           // right half of 420 mm at 300 DPI
        assertEquals((int) (3507 * 0.6), a3.getHeight(), 3); // 15 % above to 45 % below
        java.awt.image.BufferedImage a4 = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(
                PdfMaterial.renderCloseUp(file, new GradingResponse.Position(1, 0.2, 0.05, Double.NaN))));
        assertEquals(2480, a4.getWidth(), 3);            // full width of 210 mm
        assertEquals((int) (3508 * 0.5), a4.getHeight(), 3); // clipped at the top: 0 to 50 %
    }
    
    @Test
    void cropsAZoneAt300Dpi(@TempDir Path dir) throws Exception {
        File file = dir.resolve("a4.pdf").toFile();
        try(PDDocument doc = new PDDocument()){
            doc.addPage(new PDPage(org.apache.pdfbox.pdmodel.common.PDRectangle.A4));
            doc.addPage(new PDPage(org.apache.pdfbox.pdmodel.common.PDRectangle.A4));
            doc.save(file);
        }
        byte[] crop = PdfMaterial.renderCrop(file, 1, 0.5, 0.25, 1, 0.75);
        java.awt.image.BufferedImage image = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(crop));
        assertEquals(1240, image.getWidth(), 3);  // half of 210 mm at 300 DPI
        assertEquals(1754, image.getHeight(), 3); // half of 297 mm
    }
    
    @Test
    void rulerMarksTheEdgesAndLeavesTheMiddleBlank(){
        java.awt.image.BufferedImage page = new java.awt.image.BufferedImage(1000, 2000, java.awt.image.BufferedImage.TYPE_BYTE_GRAY);
        java.awt.Graphics2D g = page.createGraphics();
        g.setColor(java.awt.Color.WHITE);
        g.fillRect(0, 0, 1000, 2000);
        g.dispose();
        PdfMaterial.drawRulers(page);
        assertTrue(darkPixels(page, 0, 990, 40, 1010) > 0, "tick at 50 % on the left edge");
        assertTrue(darkPixels(page, 960, 990, 1000, 1010) > 0, "tick at 50 % on the right edge");
        assertTrue(darkPixels(page, 490, 0, 510, 40) > 0, "tick at 50 % on the top edge");
        assertEquals(0, darkPixels(page, 200, 200, 800, 1800), "the writing area stays untouched");
    }
    
    private static int darkPixels(java.awt.image.BufferedImage image, int x0, int y0, int x1, int y1){
        int count = 0;
        for(int x = x0; x < x1; x++) for(int y = y0; y < y1; y++) if((image.getRGB(x, y) & 0xFF) < 128) count++;
        return count;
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
