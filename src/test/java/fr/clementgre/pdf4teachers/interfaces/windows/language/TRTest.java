package fr.clementgre.pdf4teachers.interfaces.windows.language;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.PropertyResourceBundle;
import java.util.ResourceBundle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TRTest {
    
    private static ResourceBundle bundle(String text) throws IOException {
        return new PropertyResourceBundle(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)));
    }
    
    @Test
    void userCopyWinsAndMissingKeysComeFromTheBundledFile() throws IOException {
        ResourceBundle bundled = bundle("a=bundled a\nnew=bundled new\n");
        ResourceBundle merged = TR.withFallback(new ByteArrayInputStream("a=user a\n".getBytes(StandardCharsets.UTF_8)), bundled);
        assertEquals("user a", merged.getString("a"));
        assertTrue(merged.containsKey("new"));
        assertEquals("bundled new", merged.getString("new"));
        assertFalse(merged.containsKey("absent"));
    }
    
    @Test
    void noBundledFileKeepsTheUserCopy() throws IOException {
        ResourceBundle merged = TR.withFallback(new ByteArrayInputStream("a=user a\n".getBytes(StandardCharsets.UTF_8)), null);
        assertEquals("user a", merged.getString("a"));
    }
}
