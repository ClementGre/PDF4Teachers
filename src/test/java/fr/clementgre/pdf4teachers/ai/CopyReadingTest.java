package fr.clementgre.pdf4teachers.ai;

import fr.clementgre.pdf4teachers.ai.GradingPrompt.ScaleLine;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class CopyReadingTest {
    
    @Test
    void readsTextsAndPositionsAndIgnoresUnknownIds(){
        CopyReading r = CopyReading.parse("""
                {"lectures": {"0": "x = 3", "7": "?"}, "positions": {"0": {"page": 1, "x": 10, "y": 50, "fin": 60, "bas": 55}}}""", Set.of(0, 1), 1);
        assertEquals("x = 3", r.texts().get(0));
        assertFalse(r.texts().containsKey(7));
        assertEquals(0.5, r.positions().get(0).y(), 1e-9);
    }
    
    @Test
    void transcriptListsEveryLineEvenWithoutAnswer(){
        CopyReading r = new CopyReading(Map.of(0, "a\nb"), Map.of());
        String t = r.transcript(List.of(new ScaleLine(0, "Ex 1 > a", 1), new ScaleLine(1, "Ex 1 > b", 1)));
        assertEquals("0 | Ex 1 > a | a / b\n1 | Ex 1 > b | (rien)", t);
    }
    
    @Test
    void readingPromptHasNoAnswerKeyAndAsksForPositions(){
        assertTrue(CopyReading.system().contains("\"lectures\""));
        assertTrue(CopyReading.system().contains("\"bas\""));
        assertFalse(CopyReading.user(List.of(new ScaleLine(0, "QCM", 4)), 2).contains("Corrigé"));
    }
    
    @Test
    void mapsImagePositionsBackToPages(){
        CopyReading r = CopyReading.parse("""
                {"lectures": {}, "positions": {"0": {"page": 2, "x": 40, "y": 30}}}""", Set.of(0), 2)
                .withPagePositions(List.of(new PdfMaterial.ImageArea(0, 0, 1), new PdfMaterial.ImageArea(1, 0.5, 1)));
        assertEquals(new GradingResponse.Position(1, 0.7, 0.3, Double.NaN, Double.NaN), r.positions().get(0));
    }
}
