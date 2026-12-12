package fr.clementgre.pdf4teachers.ai;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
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
    
    // Long side of every page image: an A3 at 150 DPI; an A4 annex gets about 212 DPI
    private static final int LONG_SIDE_PIXELS = 2480;
    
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
    
    /** From 15 % above to 45 % below the answer, on its half of a landscape page or the full width of a portrait one. */
    public static byte[] renderCloseUp(File pdf, GradingResponse.Position position) throws IOException {
        boolean landscape;
        try(PDDocument doc = Loader.loadPDF(pdf)){
            PDRectangle box = doc.getPage(position.page()).getMediaBox();
            landscape = box.getWidth() > box.getHeight();
        }
        double left = !landscape ? 0 : position.x() < 0.5 ? 0 : 0.5;
        return renderCrop(pdf, position.page(), left, position.y() - 0.15, landscape ? left + 0.5 : 1, position.y() + 0.45);
    }
    
    /** A zone of a page (fractions of its size) as a grayscale JPEG at 300 DPI: a close-up for small handwriting. */
    public static byte[] renderCrop(File pdf, int page, double x0, double y0, double x1, double y1) throws IOException {
        try(PDDocument doc = Loader.loadPDF(pdf)){
            BufferedImage image = new PDFRenderer(doc).renderImageWithDPI(page, 300, ImageType.GRAY);
            int left = (int) (clamp(x0) * image.getWidth()), top = (int) (clamp(y0) * image.getHeight());
            int width = Math.max(1, (int) (clamp(x1) * image.getWidth()) - left), height = Math.max(1, (int) (clamp(y1) * image.getHeight()) - top);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            if(!ImageIO.write(image.getSubimage(left, top, width, height), "jpg", out)) throw new IOException("No JPEG writer available");
            return out.toByteArray();
        }
    }
    
    private static double clamp(double fraction){
        return Math.max(0, Math.min(1, fraction));
    }
    
    /** Each page as a grayscale JPEG with rulers. */
    public static List<byte[]> renderPages(File pdf) throws IOException {
        // Not the document the app displays
        try(PDDocument doc = Loader.loadPDF(pdf)){
            PDFRenderer renderer = new PDFRenderer(doc);
            List<byte[]> pages = new ArrayList<>();
            for(int i = 0; i < doc.getNumberOfPages(); i++){
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                PDRectangle box = doc.getPage(i).getMediaBox();
                float dpi = LONG_SIDE_PIXELS * 72f / Math.max(box.getWidth(), box.getHeight());
                BufferedImage image = renderer.renderImageWithDPI(i, dpi, ImageType.GRAY);
                drawRulers(image);
                if(!ImageIO.write(image, "jpg", out))
                    throw new IOException("No JPEG writer available");
                pages.add(out.toByteArray());
            }
            return pages;
        }
    }
}
