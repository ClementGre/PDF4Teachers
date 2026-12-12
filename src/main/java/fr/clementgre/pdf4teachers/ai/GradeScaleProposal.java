package fr.clementgre.pdf4teachers.ai;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Grade scale read by the model from the answer key: exercises, each with optional questions (two levels at most). */
public class GradeScaleProposal {
    
    /** total is the model's declared total; for an exercise with questions, the app computes the sum itself. */
    public record Line(String name, double total, List<Line> questions) {
        public double effectiveTotal(){
            return questions.isEmpty() ? total : questions.stream().mapToDouble(Line::total).sum();
        }
    }
    
    public static String system(){
        return """
                Tu reçois le corrigé d'une évaluation, avec son barème (les points sont souvent entre crochets).
                Donne la structure du barème sur deux niveaux au maximum : exercice, puis question (a, b, c...).
                Additionne les sous-points d'une même question : c) 1) et c) 2) donnent une seule question c).
                Un exercice sans questions (par exemple un QCM) a une liste de questions vide. Exclus les bonus hors barème.
                Réponds uniquement par un objet JSON, sans autre texte :
                {"lignes": [{"nom": "Exercice 1", "total": 4, "questions": [{"nom": "a", "total": 1}, ...]}, ...]}""";
    }
    
    public static List<Line> parse(String modelText){
        List<Line> lines = new ArrayList<>();
        if(GradingResponse.loadJson(modelText).get("lignes") instanceof List<?> items){
            for(Object item : items){
                if(!(item instanceof Map<?, ?> exercise)) continue;
                List<Line> questions = new ArrayList<>();
                if(exercise.get("questions") instanceof List<?> questionItems){
                    for(Object questionItem : questionItems){
                        if(!(questionItem instanceof Map<?, ?> question)) continue;
                        Double total = positive(question.get("total"));
                        if(total != null) questions.add(new Line(name(question.get("nom"), questions.size() + 1), total, List.of()));
                    }
                }
                Double declared = positive(exercise.get("total"));
                double total = declared != null ? declared : questions.stream().mapToDouble(Line::total).sum();
                if(total > 0) lines.add(new Line(name(exercise.get("nom"), lines.size() + 1), total, List.copyOf(questions)));
            }
        }
        if(lines.isEmpty()) throw new IllegalArgumentException("No grade scale in the model answer: " + modelText);
        return lines;
    }
    
    /** "name|declared total|sum of questions" for each exercise whose questions do not add up to its declared total. */
    public static List<String> sumMismatches(List<Line> lines){
        return lines.stream()
                .filter(line -> !line.questions().isEmpty() && Math.abs(line.total() - line.effectiveTotal()) > 0.001)
                .map(line -> line.name() + "|" + format(line.total()) + "|" + format(line.effectiveTotal()))
                .toList();
    }
    
    public static String preview(List<Line> lines){
        StringBuilder text = new StringBuilder();
        for(Line line : lines){
            text.append(line.name()).append(" /").append(format(line.effectiveTotal())).append('\n');
            for(Line question : line.questions()){
                text.append("  ").append(question.name()).append(" /").append(format(question.total())).append('\n');
            }
        }
        return text.append("Total /").append(format(lines.stream().mapToDouble(Line::effectiveTotal).sum())).toString();
    }
    
    /** French number: 3,5 and 4 (not 4,0). */
    public static String format(double number){
        return number == Math.rint(number) ? String.valueOf((long) number) : String.valueOf(number).replace('.', ',');
    }
    
    private static Double positive(Object value){
        Double number = GradingResponse.toDouble(value);
        return number != null && number > 0 ? number : null;
    }
    
    // "\" separates levels in grade paths: it cannot appear in a name.
    private static String name(Object value, int position){
        String name = value == null ? "" : value.toString().replace("\\", "").trim();
        return name.isEmpty() ? "Ligne " + position : name;
    }
}
