package fr.clementgre.pdf4teachers.ai;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class PromptsTest {
    
    @Test
    void loadsAPromptFileWithoutTrailingNewline(){
        String prompt = Prompts.load("grading-system.txt");
        assertTrue(prompt.startsWith("Tu es un enseignant"));
        assertFalse(prompt.endsWith("\n"));
    }
    
    @Test
    void fillsPlaceholders(){
        String prompt = Prompts.load("grading-user.txt", Map.of("images", "3", "bareme", "0 | QCM | 4.0", "corrige", "CORRIGÉ", "consignes", "", "reference", ""));
        assertEquals("La copie est envoyée en 3 images, dans l'ordre.\n\nBarème (identifiant | ligne | total) :\n0 | QCM | 4.0\n\nCorrigé :\nCORRIGÉ", prompt);
    }
    
    @Test
    void doesNotReplaceInsideInsertedValues(){
        String prompt = Prompts.load("grading-user.txt", Map.of("images", "2", "bareme", "{corrige}", "corrige", "d = {\"a\": 1} {images}", "consignes", "", "reference", ""));
        assertTrue(prompt.contains("total) :\n{corrige}\n"));
        assertTrue(prompt.endsWith("d = {\"a\": 1} {images}"));
    }
    
    @Test
    void missingPromptFails(){
        assertThrows(IllegalStateException.class, () -> Prompts.load("absent.txt"));
    }
}
