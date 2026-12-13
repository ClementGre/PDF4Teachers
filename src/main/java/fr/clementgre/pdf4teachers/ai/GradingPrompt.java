package fr.clementgre.pdf4teachers.ai;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Messages sent to the model to grade one copy. */
public class GradingPrompt {
    
    /** One grade scale leaf: id sent to the model, path such as "Ex 1 > a", and its total. */
    public record ScaleLine(int id, String path, double total) {}
    
    public static String system(){
        return Prompts.load("grading-system.txt");
    }
    
    /** instructions: the teacher's own grading rules; reference: the validated copy (ReferenceCopy). Both may be blank. */
    public static String user(List<ScaleLine> lines, String answerKey, int imageCount, String instructions, String reference){
        String scale = lines.stream().map(line -> line.id() + " | " + line.path() + " | " + line.total()).collect(Collectors.joining("\n"));
        String rules = instructions.isBlank() ? "" : Prompts.load("grading-instructions.txt", Map.of("consignes", instructions.strip()));
        String example = reference.isBlank() ? "" : Prompts.load("grading-reference.txt", Map.of("reference", reference.strip()));
        return Prompts.load("grading-user.txt", Map.of("images", String.valueOf(imageCount), "bareme", scale, "corrige", answerKey, "consignes", rules, "reference", example));
    }
}
