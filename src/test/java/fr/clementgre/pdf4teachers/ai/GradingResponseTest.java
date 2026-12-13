package fr.clementgre.pdf4teachers.ai;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class GradingResponseTest {
    
    private final Map<Integer, Double> totals = Map.of(0, 2.0, 1, 1.5, 2, 4.0);
    
    @Test
    void parsesPlainJson(){
        GradingResponse r = GradingResponse.parse("{\"notes\": {\"0\": 1.5, \"1\": 1}, \"appreciation\": \"Bien.\"}", totals, 2);
        assertEquals(Map.of(0, 1.5, 1, 1.0), r.grades());
        assertEquals("Bien.", r.appreciation());
    }
    
    @Test
    void parsesJsonWrappedInTextAndFences(){
        GradingResponse r = GradingResponse.parse("Voici :\n```json\n{\n\t\"notes\": {\"2\": 3}\n}\n```\nFin.", totals, 2);
        assertEquals(Map.of(2, 3.0), r.grades());
        assertEquals("", r.appreciation());
    }
    
    @Test
    void acceptsFrenchDecimalCommaAndQuotedNumbers(){
        GradingResponse r = GradingResponse.parse("{\"notes\": {\"0\": \"1,5\", \"1\": \"0.5\"}}", totals, 2);
        assertEquals(Map.of(0, 1.5, 1, 0.5), r.grades());
    }
    
    @Test
    void readsUnquotedFrenchDecimalComma(){
        GradingResponse r = GradingResponse.parse("{\"notes\": {\"0\": 1,5, \"1\": 1}}", totals, 2);
        assertEquals(Map.of(0, 1.5, 1, 1.0), r.grades());
    }
    
    @Test
    void keepsDecimalCommaInsideAppreciation(){
        GradingResponse r = GradingResponse.parse("{\"notes\": {}, \"appreciation\": \"Note : 12,5 sur 20.\"}", totals, 2);
        assertEquals("Note : 12,5 sur 20.", r.appreciation());
    }
    
    @Test
    void ignoresNonFiniteGrades(){
        GradingResponse r = GradingResponse.parse("{\"notes\": {\"0\": \"NaN\", \"1\": \"Infinity\", \"2\": .inf}}", totals, 2);
        assertEquals(Map.of(), r.grades());
    }
    
    @Test
    void clampsToZeroAndTotal(){
        GradingResponse r = GradingResponse.parse("{\"notes\": {\"0\": 5, \"1\": -1}}", totals, 2);
        assertEquals(Map.of(0, 2.0, 1, 0.0), r.grades());
    }
    
    @Test
    void ignoresUnknownIdsAndNonNumbers(){
        GradingResponse r = GradingResponse.parse("{\"notes\": {\"9\": 1, \"0\": \"abc\", \"1\": null}}", totals, 2);
        assertEquals(Map.of(), r.grades());
    }
    
    @Test
    void keepsAccentsAndUnicodeEscapes(){
        GradingResponse r = GradingResponse.parse("{\"notes\": {}, \"appreciation\": \"Tr\\u00e8s bien : à revoir.\"}", totals, 2);
        assertEquals("Très bien : à revoir.", r.appreciation());
    }
    
    @Test
    void parsesPositionsWithZeroBasedPages(){
        GradingResponse r = GradingResponse.parse("{\"notes\": {\"0\": 1}, \"positions\": {\"0\": {\"page\": 2, \"x\": 60, \"y\": \"30,5\"}}}", totals, 2);
        assertEquals(Map.of(0, new GradingResponse.Position(1, 0.6, 0.305, Double.NaN, Double.NaN)), r.positions());
    }

    @Test
    void dropsPositionsOutsideTheCopyOrIncomplete(){
        GradingResponse r = GradingResponse.parse("""
                {"notes": {}, "positions": {
                  "0": {"page": 3, "x": 0.5, "y": 0.5},
                  "1": {"page": 0, "x": 0.5, "y": 0.5},
                  "2": {"page": 1, "x": 0.5},
                  "9": {"page": 1, "x": 0.5, "y": 0.5}
                }}""", totals, 2);
        assertEquals(Map.of(), r.positions());
    }

    @Test
    void clampsPositionsInsideThePage(){
        GradingResponse r = GradingResponse.parse("{\"notes\": {}, \"positions\": {\"0\": {\"page\": 1, \"x\": -20, \"y\": 140}}}", totals, 2);
        assertEquals(new GradingResponse.Position(0, 0, 1, Double.NaN, Double.NaN), r.positions().get(0));
    }

    @Test
    void placesTheGradeLeftOfTheAnswerInGridUnits(){
        GradingResponse.Position p = new GradingResponse.Position(0, 0.5, 0.25, 0.8, Double.NaN);
        assertEquals((int) (165400 * 0.5 - 1000 - 165400 * 0.005), p.beforeStartX(1000));
        assertEquals((int) (233900 * 0.25), p.realY());
        assertEquals((int) (165400 * 0.01), new GradingResponse.Position(0, 0.02, 0, Double.NaN, Double.NaN).beforeStartX(5000));
    }

    @Test
    void readsAnswerEndAndRemarks(){
        GradingResponse r = GradingResponse.parse("{\"notes\": {}, \"positions\": {\"0\": {\"page\": 1, \"x\": 55, \"y\": 44, \"fin\": 90}},"
                + " \"remarques\": {\"0\": \" Lu : 5. \", \"1\": \" \", \"9\": \"inconnue\"}}", totals, 2);
        assertEquals(new GradingResponse.Position(0, 0.55, 0.44, 0.9, Double.NaN), r.positions().get(0));
        assertEquals(Map.of(0, "Lu : 5."), r.remarks());
    }
    
    @Test
    void placesTheGradeAfterTheAnswerEndInsideThePage(){
        GradingResponse.Position p = new GradingResponse.Position(0, 0.5, 0.25, 0.8, Double.NaN);
        assertEquals((int) (165400 * 0.8 + 165400 * 0.005), p.afterEndX(1000));
        assertEquals((int) (165400 * 0.99 - 5000), new GradingResponse.Position(0, 0.5, 0.25, 0.99, Double.NaN).afterEndX(5000));
        assertEquals((int) (165400 * 0.5), p.startX());
    }
    
    private static final String QCM = """
            {"notes": {"0": 2, "1": 1}, "remarques": {"0": "texte du modèle"}, "qcm": {"0": {
              "lus": {"1": "A", "2": "b", "3": "C", "4": "A", "5": "C", "6": "A", "7": "B", "8": "C"},
              "attendues": {"1": "A", "2": "B", "3": "A", "4": "C", "5": "A", "6": "C", "7": "B", "8": "B"},
              "bonne": 0.5, "fausse": -0.25, "vide": 0}}}""";
    
    @Test
    void computesTheQcmGradeFromLettersAndRule(){
        GradingResponse r = GradingResponse.parse(QCM, totals, 2);
        assertEquals(0.25, r.grades().get(0)); // 3 right x 0.5, 5 wrong x -0.25
        assertEquals(1.0, r.grades().get(1));
        assertEquals("1A ✓  2B ✓  3C ✗ (3A)  4A ✗ (4C)  5C ✗ (5A)  6A ✗ (6C)  7B ✓  8C ✗ (8B)", r.remarks().get(0));
    }
    
    @Test
    void blankQcmAnswersUseTheBlankPointsAndTheGradeNeverGoesNegative(){
        GradingResponse r = GradingResponse.parse("""
                {"notes": {}, "qcm": {"1": {"lus": {"1": "", "2": "B", "3": null},
                  "attendues": {"1": "A", "2": "A", "3": "A"}, "bonne": 1, "fausse": -1, "vide": 0}}}""", totals, 2);
        assertEquals(0.0, r.grades().get(1));
        assertEquals("1- ✗ (1A)  2B ✗ (2A)  3- ✗ (3A)", r.remarks().get(1));
    }
    
    @Test
    void keepsTheModelGradeWhenTheQcmRuleIsIncomplete(){
        GradingResponse r = GradingResponse.parse("""
                {"notes": {"0": 1.5}, "qcm": {"0": {"lus": {"1": "A"}, "attendues": {"1": "A"}}},
                 "remarques": {"0": "du modèle"}}""", totals, 2);
        assertEquals(1.5, r.grades().get(0));
        assertEquals("du modèle", r.remarks().get(0));
    }
    
    @Test
    void readsTheBottomOfTheAnswer(){
        GradingResponse r = GradingResponse.parse("{\"notes\": {}, \"positions\": {\"0\": {\"page\": 1, \"x\": 10, \"y\": 30, \"bas\": 45}}}", totals, 2);
        assertEquals(0.45, r.positions().get(0).bottom(), 1e-9);
        assertEquals((int) (233900 * 0.45), r.positions().get(0).bottomY());
    }
    
    @Test
    void mapsImagePositionsBackToPages(){
        GradingResponse r = GradingResponse.parse("""
                {"notes": {}, "positions": {"0": {"page": 2, "x": 40, "y": 30, "fin": 80}, "1": {"page": 3, "x": 10, "y": 50}}}""", totals, 3)
                .withPagePositions(List.of(new PdfMaterial.ImageArea(0, 0, 0.5), new PdfMaterial.ImageArea(0, 0.5, 1), new PdfMaterial.ImageArea(1, 0, 1)));
        assertEquals(new GradingResponse.Position(0, 0.7, 0.3, 0.9, Double.NaN), r.positions().get(0));
        assertEquals(new GradingResponse.Position(1, 0.1, 0.5, Double.NaN, Double.NaN), r.positions().get(1));
    }
    
    @Test
    void withPositionsReplacesPositionsAndKeepsGrades(){
        GradingResponse r = GradingResponse.parse("{\"notes\": {\"0\": 1.5}, \"appreciation\": \"Bien.\"}", totals, 2);
        GradingResponse.Position p = new GradingResponse.Position(1, 0.2, 0.3, Double.NaN, Double.NaN);
        GradingResponse moved = r.withPositions(Map.of(0, p));
        assertEquals(Map.of(0, p), moved.positions());
        assertEquals(r.grades(), moved.grades());
        assertEquals("Bien.", moved.appreciation());
    }
    
    @Test
    void rejectsTextWithoutJson(){
        assertThrows(IllegalArgumentException.class, () -> GradingResponse.parse("Je ne peux pas.", totals, 2));
    }
}
