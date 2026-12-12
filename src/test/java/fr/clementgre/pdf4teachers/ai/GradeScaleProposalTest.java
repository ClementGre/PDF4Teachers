package fr.clementgre.pdf4teachers.ai;

import fr.clementgre.pdf4teachers.ai.GradeScaleProposal.Line;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class GradeScaleProposalTest {
    
    private static final String SAMPLE = """
            Voici le barème :
            {"lignes": [
              {"nom": "QCM", "total": 4, "questions": []},
              {"nom": "Exercice 1", "total": 4, "questions": [{"nom": "a", "total": 1}, {"nom": "b", "total": 1}]},
              {"nom": "Exercice 2", "total": 3,5, "questions": [{"nom": "a", "total": 1}, {"nom": "b", "total": 0,5}]}
            ]}""";
    
    @Test
    void parsesExercisesAndQuestions(){
        List<Line> lines = GradeScaleProposal.parse(SAMPLE);
        assertEquals(3, lines.size());
        assertEquals(new Line("QCM", 4, List.of()), lines.get(0));
        assertEquals(new Line("Exercice 1", 4, List.of(new Line("a", 1, List.of()), new Line("b", 1, List.of()))), lines.get(1));
        assertEquals(3.5, lines.get(2).total());
        assertEquals(0.5, lines.get(2).questions().get(1).total());
    }
    
    @Test
    void dropsInvalidTotals(){
        List<Line> lines = GradeScaleProposal.parse("""
                {"lignes": [
                  {"nom": "A", "total": -1},
                  {"nom": "B", "total": "abc"},
                  {"nom": "C", "total": "NaN"},
                  {"nom": "D", "total": 2, "questions": [{"nom": "a", "total": 0}, {"nom": "b", "total": null}]},
                  {"nom": "E", "total": 0, "questions": [{"nom": "a", "total": 0}]}
                ]}""");
        assertEquals(List.of(new Line("D", 2, List.of())), lines);
    }
    
    @Test
    void cleansNames(){
        List<Line> lines = GradeScaleProposal.parse("{\"lignes\": [{\"nom\": \"Ex\\\\1\", \"total\": 1}, {\"nom\": \" \", \"total\": 2}]}");
        assertEquals("Ex1", lines.get(0).name());
        assertEquals("Ligne 2", lines.get(1).name());
    }
    
    @Test
    void exerciseTotalComesFromQuestionsWhenMissing(){
        List<Line> lines = GradeScaleProposal.parse("{\"lignes\": [{\"nom\": \"Ex\", \"questions\": [{\"nom\": \"a\", \"total\": 1.5}]}]}");
        assertEquals(1.5, lines.getFirst().total());
    }
    
    @Test
    void makesDuplicateNamesUniquePerLevel(){
        List<Line> lines = GradeScaleProposal.parse("""
                {"lignes": [
                  {"nom": "Ex", "total": 1, "questions": [{"nom": "a", "total": 1}, {"nom": "a", "total": 2}]},
                  {"nom": "Ex", "total": 2},
                  {"nom": "Ex\\\\", "total": 3}
                ]}""");
        assertEquals(List.of("Ex", "Ex (2)", "Ex (3)"), lines.stream().map(Line::name).toList());
        assertEquals(List.of("a", "a (2)"), lines.getFirst().questions().stream().map(Line::name).toList());
    }
    
    @Test
    void reportsSumMismatches(){
        List<Line> lines = List.of(new Line("Ex 1", 4, List.of(new Line("a", 1, List.of()), new Line("b", 2, List.of()))),
                new Line("Ex 2", 2, List.of(new Line("a", 2, List.of()))), new Line("QCM", 4, List.of()));
        assertEquals(List.of(new GradeScaleProposal.Mismatch("Ex 1", 4, 3)), GradeScaleProposal.sumMismatches(lines));
    }
    
    @Test
    void rejectsEmptyScale(){
        assertThrows(IllegalArgumentException.class, () -> GradeScaleProposal.parse("{\"lignes\": []}"));
        assertThrows(IllegalArgumentException.class, () -> GradeScaleProposal.parse("pas de barème"));
    }
    
    @Test
    void previewListsLinesAndTotal(){
        assertEquals("""
                QCM /4
                Exercice 2 /3,5
                  a /1
                  b /2,5
                Total /7,5""", GradeScaleProposal.preview(List.of(new Line("QCM", 4, List.of()),
                new Line("Exercice 2", 3.5, List.of(new Line("a", 1, List.of()), new Line("b", 2.5, List.of()))))));
    }
    
    @Test
    void systemPromptAsksForTheJsonShape(){
        assertTrue(GradeScaleProposal.system().contains("\"lignes\""));
        assertTrue(GradeScaleProposal.system().contains("\"questions\""));
        assertTrue(GradeScaleProposal.system().contains("critère"));
    }
}
