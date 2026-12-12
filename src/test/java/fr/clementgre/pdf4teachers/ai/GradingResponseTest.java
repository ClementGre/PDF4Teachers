package fr.clementgre.pdf4teachers.ai;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class GradingResponseTest {
    
    private final Map<Integer, Double> totals = Map.of(0, 2.0, 1, 1.5, 2, 4.0);
    
    @Test
    void parsesPlainJson(){
        GradingResponse r = GradingResponse.parse("{\"notes\": {\"0\": 1.5, \"1\": 1}, \"appreciation\": \"Bien.\"}", totals);
        assertEquals(Map.of(0, 1.5, 1, 1.0), r.grades());
        assertEquals("Bien.", r.appreciation());
    }
    
    @Test
    void parsesJsonWrappedInTextAndFences(){
        GradingResponse r = GradingResponse.parse("Voici :\n```json\n{\n\t\"notes\": {\"2\": 3}\n}\n```\nFin.", totals);
        assertEquals(Map.of(2, 3.0), r.grades());
        assertEquals("", r.appreciation());
    }
    
    @Test
    void acceptsFrenchDecimalCommaAndQuotedNumbers(){
        GradingResponse r = GradingResponse.parse("{\"notes\": {\"0\": \"1,5\", \"1\": \"0.5\"}}", totals);
        assertEquals(Map.of(0, 1.5, 1, 0.5), r.grades());
    }
    
    @Test
    void readsUnquotedFrenchDecimalComma(){
        GradingResponse r = GradingResponse.parse("{\"notes\": {\"0\": 1,5, \"1\": 1}}", totals);
        assertEquals(Map.of(0, 1.5, 1, 1.0), r.grades());
    }
    
    @Test
    void keepsDecimalCommaInsideAppreciation(){
        GradingResponse r = GradingResponse.parse("{\"notes\": {}, \"appreciation\": \"Note : 12,5 sur 20.\"}", totals);
        assertEquals("Note : 12,5 sur 20.", r.appreciation());
    }
    
    @Test
    void ignoresNonFiniteGrades(){
        GradingResponse r = GradingResponse.parse("{\"notes\": {\"0\": \"NaN\", \"1\": \"Infinity\", \"2\": .inf}}", totals);
        assertEquals(Map.of(), r.grades());
    }
    
    @Test
    void clampsToZeroAndTotal(){
        GradingResponse r = GradingResponse.parse("{\"notes\": {\"0\": 5, \"1\": -1}}", totals);
        assertEquals(Map.of(0, 2.0, 1, 0.0), r.grades());
    }
    
    @Test
    void ignoresUnknownIdsAndNonNumbers(){
        GradingResponse r = GradingResponse.parse("{\"notes\": {\"9\": 1, \"0\": \"abc\", \"1\": null}}", totals);
        assertEquals(Map.of(), r.grades());
    }
    
    @Test
    void keepsAccentsAndUnicodeEscapes(){
        GradingResponse r = GradingResponse.parse("{\"notes\": {}, \"appreciation\": \"Tr\\u00e8s bien : à revoir.\"}", totals);
        assertEquals("Très bien : à revoir.", r.appreciation());
    }
    
    @Test
    void rejectsTextWithoutJson(){
        assertThrows(IllegalArgumentException.class, () -> GradingResponse.parse("Je ne peux pas.", totals));
    }
}
