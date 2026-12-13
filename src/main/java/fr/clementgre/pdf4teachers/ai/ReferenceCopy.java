package fr.clementgre.pdf4teachers.ai;

import fr.clementgre.pdf4teachers.ai.GradingPrompt.ScaleLine;

import java.util.List;
import java.util.Map;

/** The copy the teacher validated, as text for the prompt of the next copies. */
public class ReferenceCopy {

    /** The texts worth sending: not blank, and not the appreciation, which often names the pupil. */
    public static List<String> remarks(List<String> texts, String appreciationPrefix){
        return texts.stream().filter(text -> !text.isBlank() && !text.startsWith(appreciationPrefix)).toList();
    }

    /** One line per grade scale line, then the texts of the copy. Empty if nothing is graded. */
    public static String describe(List<ScaleLine> lines, Map<Integer, Double> grades, List<String> texts){
        if(grades.isEmpty()) return "";
        StringBuilder out = new StringBuilder();
        for(ScaleLine line : lines){
            Double grade = grades.get(line.id());
            out.append(line.id()).append(" | ").append(line.path()).append(" | ")
                    .append(grade == null ? "non noté" : String.valueOf(grade)).append(" / ").append(line.total()).append("\n");
        }
        if(!texts.isEmpty()) out.append("Remarques :\n").append(String.join("\n", texts)).append("\n");
        return out.toString().strip();
    }
}
