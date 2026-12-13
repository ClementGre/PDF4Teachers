package fr.clementgre.pdf4teachers.ai;

import fr.clementgre.pdf4teachers.ai.GradingPrompt.ScaleLine;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReferenceCopyTest {

    @Test
    void describesGradesAndTexts(){
        String d = ReferenceCopy.describe(
                List.of(new ScaleLine(0, "Ex 1 > a", 1), new ScaleLine(1, "Ex 2", 3)),
                Map.of(0, 0.5), List.of("Unité oubliée"));
        assertTrue(d.contains("0 | Ex 1 > a | 0.5 / 1.0"));
        assertTrue(d.contains("1 | Ex 2 | non noté / 3.0"));
        assertTrue(d.contains("Unité oubliée"));
    }

    @Test
    void remarksLeaveOutTheAppreciation(){
        // The appreciation often names the pupil: it must not reach the other copies
        assertEquals(List.of("Unité oubliée"), ReferenceCopy.remarks(List.of("Appréciation : Bravo Léa", "Unité oubliée", "  "), "Appréciation : "));
    }

    @Test
    void emptyWhenNothingIsGraded(){
        assertEquals("", ReferenceCopy.describe(List.of(new ScaleLine(0, "Ex 1", 2)), Map.of(), List.of("x")));
    }
}
