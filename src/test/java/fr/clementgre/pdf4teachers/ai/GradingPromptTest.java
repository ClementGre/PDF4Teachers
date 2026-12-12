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
        String u = GradingPrompt.user(List.of(new ScaleLine(0, "Ex 1 > a", 0.5), new ScaleLine(1, "Ex 2", 3.5)), "CORRIGÉ X", 3);
        assertTrue(u.contains("0 | Ex 1 > a | 0.5"));
        assertTrue(u.contains("1 | Ex 2 | 3.5"));
        assertTrue(u.indexOf("Ex 2") < u.indexOf("CORRIGÉ X"));
        assertTrue(u.contains("3 pages"));
    }
    
    @Test
    void qcmLettersPromptListsTheQcmLines(){
        String u = GradingPrompt.qcmLettersUser(List.of(new ScaleLine(0, "QCM", 4)), Map.of(0, 8));
        assertTrue(u.contains("0 | QCM | 1 à 8"));
        assertTrue(GradingPrompt.qcmLettersSystem().contains("\"qcm\""));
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
        assertTrue(GradingPrompt.system().contains("\"qcm\""));
        assertTrue(GradingPrompt.system().contains("\"attendues\""));
        assertTrue(GradingPrompt.system().contains("ni prénom"));
        assertFalse(GradingPrompt.system().contains("bienveillantes"));
        assertFalse(GradingPrompt.system().matches("(?s).*[«»].*"), "straight quotes only");
    }
}
