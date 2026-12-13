package fr.clementgre.pdf4teachers.ai;

import fr.clementgre.pdf4teachers.ai.GradingPrompt.ScaleLine;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GradingPromptTest {
    
    @Test
    void userPromptListsLinesThenAnswerKey(){
        String u = GradingPrompt.user(List.of(new ScaleLine(0, "Ex 1 > a", 0.5), new ScaleLine(1, "Ex 2", 3.5)), "CORRIGÉ X", 3, "", "");
        assertTrue(u.contains("0 | Ex 1 > a | 0.5"));
        assertTrue(u.contains("1 | Ex 2 | 3.5"));
        assertTrue(u.indexOf("Ex 2") < u.indexOf("CORRIGÉ X"));
        assertTrue(u.contains("3 images"));
    }
    
    @Test
    void addsTheTeachersInstructionsWhenGiven(){
        List<ScaleLine> lines = List.of(new ScaleLine(0, "QCM", 4));
        String with = GradingPrompt.user(lines, "CORRIGÉ", 2, "Seul le trou est noté.", "");
        assertTrue(with.contains("Seul le trou est noté."));
        assertTrue(with.indexOf("CORRIGÉ") < with.indexOf("Seul le trou est noté."));
        assertFalse(GradingPrompt.user(lines, "CORRIGÉ", 2, "  ", "").contains("Consignes"));
    }

    @Test
    void addsTheReferenceCopyAfterTheAnswerKey(){
        List<ScaleLine> lines = List.of(new ScaleLine(0, "QCM", 4));
        String with = GradingPrompt.user(lines, "CORRIGÉ", 2, "", "0 | QCM | 3 / 4");
        assertTrue(with.contains("0 | QCM | 3 / 4"));
        assertTrue(with.indexOf("CORRIGÉ") < with.indexOf("0 | QCM | 3 / 4"));
        assertFalse(GradingPrompt.user(lines, "CORRIGÉ", 2, "", "").contains("référence"));
    }
    
    @Test
    void systemPromptAsksForJsonShape(){
        assertTrue(GradingPrompt.system().contains("\"notes\""));
        assertTrue(GradingPrompt.system().contains("\"appreciation\""));
        assertTrue(GradingPrompt.system().contains("\"positions\""));
        assertTrue(GradingPrompt.system().contains("règle"));
        assertTrue(GradingPrompt.system().contains("aucune réponse"));
        assertTrue(GradingPrompt.system().contains("\"fin\""));
        assertTrue(GradingPrompt.system().contains("\"remarques\""));
        assertTrue(GradingPrompt.system().contains("jamais seulement"));
        assertTrue(GradingPrompt.system().contains("À revoir"));
        assertTrue(GradingPrompt.system().contains("numéro de l'image"));
        assertTrue(GradingPrompt.system().contains("strict"));
        assertTrue(GradingPrompt.system().contains("\"bas\""));
        assertTrue(GradingPrompt.system().contains("\"qcm\""));
        assertTrue(GradingPrompt.system().contains("\"attendues\""));
        assertTrue(GradingPrompt.system().contains("ni prénom"));
        assertFalse(GradingPrompt.system().contains("bienveillantes"));
        assertFalse(GradingPrompt.system().matches("(?s).*[«»].*"), "straight quotes only");
    }
    
    @Test
    void systemPromptKeepsItsParagraphOrder(){
        String s = GradingPrompt.system();
        assertTrue(s.indexOf("Sois strict") < s.indexOf("Pour chaque ligne, indique aussi où commence"));
        assertTrue(s.indexOf("Pour chaque ligne, indique aussi où commence") < s.indexOf("Pour chaque ligne qui n'a pas tous ses points"));
        assertTrue(s.indexOf("Réponds uniquement par un objet JSON") < s.indexOf("L'appréciation est celle"));
    }
    
    @Test
    void textUserKeepsTheInstructionsAndTheReference(){
        String u = GradingPrompt.textUser(List.of(new ScaleLine(0, "QCM", 4)), "CORRIGÉ", "0 | QCM | A", "Seul le trou est noté.", "0 | QCM | 3 / 4");
        assertTrue(u.contains("Seul le trou est noté."));
        assertTrue(u.contains("0 | QCM | 3 / 4"));
    }
    
    @Test
    void textPromptsSendTheTranscriptAndNoImage(){
        String u = GradingPrompt.textUser(List.of(new ScaleLine(0, "Ex 1 > a", 1)), "CORRIGÉ", "0 | Ex 1 > a | x = 3", "", "");
        assertTrue(u.contains("0 | Ex 1 > a | x = 3"));
        assertFalse(u.contains("images"));
        assertTrue(GradingPrompt.textSystem().contains("\"qcm\""));
        assertTrue(GradingPrompt.textSystem().contains("À revoir"));
        assertFalse(GradingPrompt.textSystem().contains("\"positions\""));
        assertFalse(GradingPrompt.textSystem().matches("(?s).*[«»].*"), "straight quotes only");
    }
}
