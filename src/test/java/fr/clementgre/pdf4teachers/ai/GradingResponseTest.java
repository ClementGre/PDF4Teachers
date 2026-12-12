package fr.clementgre.pdf4teachers.ai;

import org.junit.jupiter.api.Test;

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
        assertEquals(Map.of(0, new GradingResponse.Position(1, 0.6, 0.305, Double.NaN)), r.positions());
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
        assertEquals(new GradingResponse.Position(0, 0, 1, Double.NaN), r.positions().get(0));
    }

    @Test
    void placesTheGradeLeftOfTheAnswerInGridUnits(){
        GradingResponse.Position p = new GradingResponse.Position(0, 0.5, 0.25, 0.8);
        assertEquals((int) (165400 * 0.5 - 1000 - 165400 * 0.005), p.beforeStartX(1000));
        assertEquals((int) (233900 * 0.25), p.realY());
        assertEquals((int) (165400 * 0.01), new GradingResponse.Position(0, 0.02, 0, Double.NaN).beforeStartX(5000));
    }

    @Test
    void readsAnswerEndAndRemarks(){
        GradingResponse r = GradingResponse.parse("{\"notes\": {}, \"positions\": {\"0\": {\"page\": 1, \"x\": 55, \"y\": 44, \"fin\": 90}},"
                + " \"remarques\": {\"0\": \" Lu : 5. \", \"1\": \" \", \"9\": \"inconnue\"}}", totals, 2);
        assertEquals(new GradingResponse.Position(0, 0.55, 0.44, 0.9), r.positions().get(0));
        assertEquals(Map.of(0, "Lu : 5."), r.remarks());
    }
    
    @Test
    void placesTheGradeAfterTheAnswerEndInsideThePage(){
        GradingResponse.Position p = new GradingResponse.Position(0, 0.5, 0.25, 0.8);
        assertEquals((int) (165400 * 0.8 + 165400 * 0.005), p.afterEndX(1000));
        assertEquals((int) (165400 * 0.99 - 5000), new GradingResponse.Position(0, 0.5, 0.25, 0.99).afterEndX(5000));
        assertEquals((int) (165400 * 0.5), p.startX());
    }
    
    @Test
    void rejectsTextWithoutJson(){
        assertThrows(IllegalArgumentException.class, () -> GradingResponse.parse("Je ne peux pas.", totals, 2));
    }
}
