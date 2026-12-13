package fr.clementgre.pdf4teachers.ai;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;

import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Answer key as text, copy as page images. */
public class PdfMaterial {
    
    
    /** The answer key has no text (probably a scan). */
    public static class NoTextException extends IOException {
        public NoTextException(File pdf){
            super("No text in " + pdf.getName());
        }
    }
    
    public static String answerKeyText(File pdf) throws IOException {
        try(PDDocument doc = Loader.loadPDF(pdf)){
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(false); // keeps the column order of a two-column answer key
            String text = stripper.getText(doc).trim();
            if(text.isEmpty()) throw new NoTextException(pdf);
            return text;
        }
    }
    
    /** 0-100 rulers on the edges: the model reads positions on them, more precisely than it estimates. */
    public static void drawRulers(BufferedImage image){
        int width = image.getWidth(), height = image.getHeight();
        int tick = Math.max(20, width / 40);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, Math.max(12, height / 60)));
        FontMetrics metrics = g.getFontMetrics();
        g.setStroke(new BasicStroke(Math.max(2, height / 600f)));
        for(int graduation = 0; graduation <= 100; graduation += 5){
            boolean labelled = graduation % 10 == 0;
            int length = labelled ? tick : tick / 2;
            String label = String.valueOf(graduation);
            int labelWidth = metrics.stringWidth(label);
            
            int y = Math.min(height - 1, graduation * height / 100);
            g.setColor(Color.BLACK);
            g.drawLine(0, y, length, y);
            g.drawLine(width - 1 - length, y, width - 1, y);
            if(labelled){
                int baseline = Math.max(metrics.getAscent(), Math.min(height - metrics.getDescent(), y + metrics.getAscent() / 2));
                label(g, metrics, label, length + 4, baseline);
                label(g, metrics, label, width - 1 - length - 4 - labelWidth, baseline);
            }
            
            int x = Math.min(width - 1, graduation * width / 100);
            g.setColor(Color.BLACK);
            g.drawLine(x, 0, x, length);
            if(labelled && graduation > 0 && graduation < 100) label(g, metrics, label, x - labelWidth / 2, length + 4 + metrics.getAscent());
        }
        g.dispose();
    }
    
    private static void label(Graphics2D g, FontMetrics metrics, String text, int x, int baseline){
        g.setColor(Color.WHITE); // keeps the number readable over ruled paper
        g.fillRect(x - 2, baseline - metrics.getAscent(), metrics.stringWidth(text) + 4, metrics.getAscent() + metrics.getDescent());
        g.setColor(Color.BLACK);
        g.drawString(text, x, baseline);
    }
    
    /** Part of a page shown by one image: page (from 0), left and right edges as fractions of the page width. */
    public record ImageArea(int page, double left, double right) {}
    
    public record PageImage(byte[] jpeg, ImageArea area) {}
    
    /**
     * Pages as grayscale JPEG at 300 DPI with rulers; a landscape page (A3 spread) is split in two halves.
     * Albert reads handwriting much better this way (72/72 QCM letters on the test copies, against 64).
     */
    public static List<PageImage> renderImages(File pdf) throws IOException {
        // Not the document the app displays
        try(PDDocument doc = Loader.loadPDF(pdf)){
            PDFRenderer renderer = new PDFRenderer(doc);
            List<PageImage> images = new ArrayList<>();
            for(int i = 0; i < doc.getNumberOfPages(); i++){
                BufferedImage page = renderer.renderImageWithDPI(i, 300, ImageType.GRAY);
                if(page.getWidth() > page.getHeight()){
                    int half = page.getWidth() / 2;
                    images.add(image(page.getSubimage(0, 0, half, page.getHeight()), new ImageArea(i, 0, 0.5)));
                    images.add(image(page.getSubimage(half, 0, page.getWidth() - half, page.getHeight()), new ImageArea(i, 0.5, 1)));
                }else images.add(image(page, new ImageArea(i, 0, 1)));
            }
            return images;
        }
    }
    
    /** Part of the page: left to right (fractions of the width), top to bottom (of the height) widened by 3 %; grayscale, no rulers. */
    public static BufferedImage renderBand(File pdf, int page, double left, double right, double top, double bottom, int dpi) throws IOException {
        try(PDDocument doc = Loader.loadPDF(pdf)){
            BufferedImage image = new PDFRenderer(doc).renderImageWithDPI(page, dpi, ImageType.GRAY);
            int width = image.getWidth(), height = image.getHeight();
            int x0 = (int) Math.round(Math.clamp(left, 0, 1) * width);
            int x1 = (int) Math.round(Math.clamp(right, 0, 1) * width);
            int y0 = (int) Math.round(Math.clamp(top - 0.03, 0, 1) * height);
            int y1 = (int) Math.round(Math.clamp(bottom + 0.03, 0, 1) * height);
            x0 = Math.min(x0, width - 1);
            y0 = Math.min(y0, height - 1);
            return image.getSubimage(x0, y0, Math.clamp(x1 - x0, 1, width - x0), Math.clamp(y1 - y0, 1, height - y0));
        }
    }
    
    private static PageImage image(BufferedImage image, ImageArea area) throws IOException {
        drawRulers(image);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        if(!ImageIO.write(image, "jpg", out)) throw new IOException("No JPEG writer available");
        return new PageImage(out.toByteArray(), area);
    }
}
