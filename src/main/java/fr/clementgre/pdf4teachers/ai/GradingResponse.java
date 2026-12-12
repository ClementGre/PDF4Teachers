package fr.clementgre.pdf4teachers.ai;

import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.error.YAMLException;

import java.util.HashMap;
import java.util.Map;

/**
 * Grades and appreciation proposed by the model, read from its text answer.
 * grades maps a grade scale line id to its grade, already clamped to [0, total].
 */
public record GradingResponse(Map<Integer, Double> grades, String appreciation) {

    public static GradingResponse parse(String modelText, Map<Integer, Double> totals){
        Map<?, ?> map = loadJson(modelText);

        Map<Integer, Double> grades = new HashMap<>();
        if(map.get("notes") instanceof Map<?, ?> notes){
            for(Map.Entry<?, ?> entry : notes.entrySet()){
                Integer id = toId(entry.getKey());
                Double grade = toDouble(entry.getValue());
                if(id == null || grade == null || !totals.containsKey(id)) continue;
                grades.put(id, Math.max(0, Math.min(totals.get(id), grade)));
            }
        }
        Object appreciation = map.get("appreciation");
        return new GradingResponse(grades, appreciation == null ? "" : appreciation.toString().trim());
    }

    /** Reads the JSON object found in a model answer, which may be wrapped in text or code fences. */
    static Map<?, ?> loadJson(String modelText){
        int start = modelText.indexOf('{');
        int end = modelText.lastIndexOf('}');
        if(start == -1 || end < start) throw new IllegalArgumentException("No JSON object in the model answer: " + modelText);

        // JSON is read as YAML (SnakeYAML is already a dependency), but YAML refuses tab indentation.
        Object root;
        try{
            String json = modelText.substring(start, end + 1).replace('\t', ' ')
                    // A French decimal comma after a key ("0": 1,5) is never valid JSON and YAML would split it into two entries.
                    .replaceAll("(\"\\s*:\\s*-?\\d+),(\\d+)", "$1.$2");
            root = new Yaml().load(json);
        }catch(YAMLException e){
            throw new IllegalArgumentException("Unreadable JSON in the model answer: " + modelText, e);
        }
        if(!(root instanceof Map<?, ?> map)) throw new IllegalArgumentException("Unexpected JSON in the model answer: " + modelText);
        return map;
    }

    private static Integer toId(Object key){
        try{
            return Integer.parseInt(String.valueOf(key).trim());
        }catch(NumberFormatException e){
            return null;
        }
    }

    /** A finite number, written as a number or as a string with a dot or a French comma; null otherwise. */
    static Double toDouble(Object value){
        Double number = null;
        if(value instanceof Number n) number = n.doubleValue();
        else if(value instanceof String text){
            try{
                number = Double.parseDouble(text.trim().replace(',', '.'));
            }catch(NumberFormatException ignored){}
        }
        return number != null && Double.isFinite(number) ? number : null;
    }
}
