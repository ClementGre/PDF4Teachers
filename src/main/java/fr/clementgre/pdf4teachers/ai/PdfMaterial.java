package fr.clementgre.pdf4teachers.ai;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;

import javax.imageio.ImageIO;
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
    
    /** Each page as a grayscale JPEG: small enough to stay under llm-proxy's request size limit. */
    public static List<byte[]> renderPages(File pdf) throws IOException {
        // Own PDDocument, independent from the one the app displays.
        try(PDDocument doc = Loader.loadPDF(pdf)){
            PDFRenderer renderer = new PDFRenderer(doc);
            List<byte[]> pages = new ArrayList<>();
            for(int i = 0; i < doc.getNumberOfPages(); i++){
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                if(!ImageIO.write(renderer.renderImageWithDPI(i, DPI, ImageType.GRAY), "jpg", out))
                    throw new IOException("No JPEG writer available");
                pages.add(out.toByteArray());
            }
            return pages;
        }
    }
}
