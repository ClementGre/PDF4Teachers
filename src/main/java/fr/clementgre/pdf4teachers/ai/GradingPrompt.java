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
    
    public static String user(List<ScaleLine> lines, String answerKey, int pageCount){
        String scale = lines.stream().map(line -> line.id() + " | " + line.path() + " | " + line.total()).collect(Collectors.joining("\n"));
        return Prompts.load("grading-user.txt", Map.of("pages", String.valueOf(pageCount), "bareme", scale, "corrige", answerKey));
    }
    
    public static String qcmLettersSystem(){
        return Prompts.load("qcm-letters-system.txt");
    }
    
    /** questionCounts: number of questions of each multiple choice line, by line id. */
    public static String qcmLettersUser(List<ScaleLine> lines, Map<Integer, Integer> questionCounts){
        String qcms = lines.stream().filter(line -> questionCounts.containsKey(line.id()))
                .map(line -> line.id() + " | " + line.path() + " | 1 à " + questionCounts.get(line.id())).collect(Collectors.joining("\n"));
        return Prompts.load("qcm-letters-user.txt", Map.of("qcm", qcms));
    }
}
