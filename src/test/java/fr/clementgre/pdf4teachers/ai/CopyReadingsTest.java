package fr.clementgre.pdf4teachers.ai;

import fr.clementgre.pdf4teachers.ai.CopyReadings.Entry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class CopyReadingsTest {

    @Test
    void savesAndLoadsByPath(@TempDir Path dir) throws IOException {
        File f = dir.resolve("c.lecture").toFile();
        CopyReadings.save(f, Map.of("Ex 1 > a", new Entry("x = 3\ny = 2", 1, 0.42, 0.55), "QCM", new Entry("1A 2C", -1, 0, 0)));
        Entry a = CopyReadings.load(f).get("Ex 1 > a");
        assertEquals("x = 3\ny = 2", a.text());
        assertEquals(1, a.page());
        assertEquals(0.55, a.bottom(), 1e-9);
        assertEquals(-1, CopyReadings.load(f).get("QCM").page());
    }

    @Test
    void missingOrBrokenFileGivesEmptyMap(@TempDir Path dir) throws IOException {
        assertTrue(CopyReadings.load(dir.resolve("absent.yml").toFile()).isEmpty());
        Path broken = Files.writeString(dir.resolve("b.yml"), "{{{");
        assertTrue(CopyReadings.load(broken.toFile()).isEmpty());
    }

    @Test
    void saveOverwrites(@TempDir Path dir) throws IOException {
        File f = dir.resolve("c.lecture").toFile();
        CopyReadings.save(f, Map.of("a", new Entry("1", 0, 0.1, 0.2)));
        CopyReadings.save(f, Map.of("b", new Entry("2", 0, 0.1, 0.2)));
        assertEquals(java.util.Set.of("b"), CopyReadings.load(f).keySet());
    }

    @Test
    void fileSitsNextToTheEditFileButIsNoYml(){
        File pdf = new File("/copies/c.pdf");
        String edit = fr.clementgre.pdf4teachers.document.editions.Edition.getEditFile(pdf).getName();
        assertEquals(edit.substring(0, edit.length() - ".yml".length()) + ".lecture", CopyReadings.fileFor(pdf).getName());
    }
}
