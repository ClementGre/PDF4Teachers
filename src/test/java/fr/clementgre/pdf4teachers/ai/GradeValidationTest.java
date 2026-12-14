package fr.clementgre.pdf4teachers.ai;

import fr.clementgre.pdf4teachers.Main;
import fr.clementgre.pdf4teachers.document.editions.Edition;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class GradeValidationTest {

    @TempDir Path dir;
    private String dataFolder;

    @BeforeEach
    void useTempDataFolder(){
        dataFolder = Main.dataFolder;
        Main.dataFolder = dir.toString() + File.separator;
    }

    @AfterEach
    void restoreDataFolder(){
        Main.dataFolder = dataFolder;
    }

    /** An edit file as Edition.save writes it, with or without the flag. */
    private File copy(String name, Boolean toValidate) throws IOException {
        File pdf = dir.resolve(name).toFile();
        if(toValidate == null) return pdf;
        File edit = Edition.getEditFile(pdf);
        edit.getParentFile().mkdirs();
        Files.writeString(edit.toPath(), "versionID: 1\ngrades: []\n" + (toValidate ? Edition.TO_VALIDATE_KEY + ": true\n" : ""));
        return pdf;
    }

    @Test
    void flagIsReadBackFromTheEditFile() throws IOException {
        assertTrue(Edition.isToValidate(Edition.getEditFile(copy("a.pdf", true))));
        assertFalse(Edition.isToValidate(Edition.getEditFile(copy("b.pdf", false))));
        assertFalse(Edition.isToValidate(Edition.getEditFile(copy("c.pdf", null))));
    }

    @Test
    void exportIsRefusedForTheCopiesToValidateOnly() throws IOException {
        File a = copy("a.pdf", true), b = copy("b.pdf", false), c = copy("c.pdf", null), d = copy("d.pdf", true);
        assertEquals(List.of(a, d), GradeValidation.toValidate(List.of(a, b, c, d)));
        assertTrue(GradeValidation.toValidate(List.of(b, c)).isEmpty());
    }

    @Test
    void unreadableEditFileIsNotExported() throws IOException {
        File pdf = dir.resolve("broken.pdf").toFile();
        File edit = Edition.getEditFile(pdf);
        edit.getParentFile().mkdirs();
        Files.writeString(edit.toPath(), "{{{");
        assertTrue(GradeValidation.isToValidate(pdf));
    }
}
