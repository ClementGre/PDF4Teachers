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

/** Reads the PDF files sent to the model: answer key as text, copy as page images. */
public class PdfMaterial {
    
    private static final int DPI = 150;
    
    /** The answer key PDF has no extractable text (it is probably a scan). */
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
    
    /**
     * Graduated rulers from 0 to 100 on the left, right and top edges, ticks every 5, numbers every 10.
     * The model reads answer positions on them: it places things far more precisely than by estimating fractions.
     * Only the images sent to the model get them, never the copy itself.
     */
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
    
    /** Each page as a grayscale JPEG with rulers: small enough to stay under llm-proxy's request size limit. */
    public static List<byte[]> renderPages(File pdf) throws IOException {
        // Own PDDocument, independent from the one the app displays.
        try(PDDocument doc = Loader.loadPDF(pdf)){
            PDFRenderer renderer = new PDFRenderer(doc);
            List<byte[]> pages = new ArrayList<>();
            for(int i = 0; i < doc.getNumberOfPages(); i++){
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                BufferedImage image = renderer.renderImageWithDPI(i, DPI, ImageType.GRAY);
                drawRulers(image);
                if(!ImageIO.write(image, "jpg", out))
                    throw new IOException("No JPEG writer available");
                pages.add(out.toByteArray());
            }
            return pages;
        }
    }
}
