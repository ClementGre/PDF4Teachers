package fr.clementgre.pdf4teachers.ai;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Messages sent to the model to grade one copy. */
public class GradingPrompt {
    
    /** One grade scale leaf: id sent to the model, path such as "Ex 1 > a", and its total. */
    public record ScaleLine(int id, String path, double total) {}
    
    public static String system(){
        return Prompts.load("grading-system.txt", sharedRules());
    }
    
    /** System message for grading from a transcript of the copy, with no image. */
    public static String textSystem(){
        return Prompts.load("grading-text-system.txt", sharedRules());
    }
    
    /** instructions: the teacher's own grading rules; reference: the validated copy (ReferenceCopy). Both may be blank. */
    public static String user(List<ScaleLine> lines, String answerKey, int imageCount, String instructions, String reference){
        return Prompts.load("grading-user.txt", Map.of("images", String.valueOf(imageCount), "bareme", scale(lines), "corrige", answerKey, "consignes", rules(instructions), "reference", example(reference)));
    }
    
    /** Same as user(), but the copy comes as a transcript (id | line | text) instead of images. */
    public static String textUser(List<ScaleLine> lines, String answerKey, String transcript, String instructions, String reference){
        return Prompts.load("grading-text-user.txt", Map.of("lecture", transcript, "bareme", scale(lines), "corrige", answerKey, "consignes", rules(instructions), "reference", example(reference)));
    }
    
    /** The paragraphs both system prompts share, each placed where its prompt needs it. */
    private static Map<String, String> sharedRules(){
        return Map.of("severite", Prompts.load("grading-severity.txt"), "remarques", Prompts.load("grading-remarks.txt"), "appreciation", Prompts.load("grading-appreciation.txt"));
    }
    
    private static String scale(List<ScaleLine> lines){
        return lines.stream().map(line -> line.id() + " | " + line.path() + " | " + line.total()).collect(Collectors.joining("\n"));
    }
    
    private static String rules(String instructions){
        return instructions.isBlank() ? "" : Prompts.load("grading-instructions.txt", Map.of("consignes", instructions.strip()));
    }
    
    private static String example(String reference){
        return reference.isBlank() ? "" : Prompts.load("grading-reference.txt", Map.of("reference", reference.strip()));
    }
}
