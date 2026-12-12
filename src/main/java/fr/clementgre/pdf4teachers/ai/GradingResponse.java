package fr.clementgre.pdf4teachers.ai;

import fr.clementgre.pdf4teachers.document.editions.elements.Element;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.error.YAMLException;

import java.util.HashMap;
import java.util.Map;

/**
 * Grades, answer positions, remarks and appreciation proposed by the model, read from its text answer.
 * grades maps a grade scale line id to its grade, already clamped to [0, total];
 * positions maps a line id to where its answer is on the copy; remarks maps a line id to the correction to write under it.
 */
public record GradingResponse(Map<Integer, Double> grades, Map<Integer, Position> positions, Map<Integer, String> remarks, String appreciation) {

    /**
     * An answer on the copy: 0-based page, x and y of its start and x of its end (NaN if unknown),
     * as fractions of the page width and height.
     */
    public record Position(int page, double x, double y, double end) {
        /** Left of the answer, in the margin, never closer than 1 % to the page edge. */
        public int beforeStartX(double widthGrid){
            return (int) Math.max(Element.GRID_WIDTH * 0.01, x * Element.GRID_WIDTH - widthGrid - Element.GRID_WIDTH * 0.005);
        }
        /** Just after the end of the answer, but never past 99 % of the page width. */
        public int afterEndX(double widthGrid){
            return (int) Math.min(Element.GRID_WIDTH * 0.99 - widthGrid, end * Element.GRID_WIDTH + Element.GRID_WIDTH * 0.005);
        }
        public int startX(){
            return (int) (x * Element.GRID_WIDTH);
        }
        public int realY(){
            return (int) (y * Element.GRID_HEIGHT);
        }
    }

    public static GradingResponse parse(String modelText, Map<Integer, Double> totals, int pageCount){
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
        Map<Integer, Position> positions = new HashMap<>();
        if(map.get("positions") instanceof Map<?, ?> items){
            for(Map.Entry<?, ?> entry : items.entrySet()){
                Integer id = toId(entry.getKey());
                if(id == null || !totals.containsKey(id) || !(entry.getValue() instanceof Map<?, ?> position)) continue;
                Double page = toDouble(position.get("page"));
                Double x = toDouble(position.get("x"));
                Double y = toDouble(position.get("y"));
                if(page == null || x == null || y == null || page != Math.rint(page) || page < 1 || page > pageCount) continue;
                Double end = toDouble(position.get("fin"));
                // The model reads x and y on the 0-100 rulers drawn on the page images
                positions.put(id, new Position(page.intValue() - 1, clamp01(x / 100), clamp01(y / 100), end == null ? Double.NaN : clamp01(end / 100)));
            }
        }
        Map<Integer, String> remarks = new HashMap<>();
        if(map.get("remarques") instanceof Map<?, ?> items){
            for(Map.Entry<?, ?> entry : items.entrySet()){
                Integer id = toId(entry.getKey());
                if(id == null || !totals.containsKey(id) || entry.getValue() == null) continue;
                String remark = entry.getValue().toString().trim();
                if(!remark.isEmpty()) remarks.put(id, remark);
            }
        }
        Object appreciation = map.get("appreciation");
        return new GradingResponse(grades, positions, remarks, appreciation == null ? "" : appreciation.toString().trim());
    }

    private static double clamp01(double value){
        return Math.max(0, Math.min(1, value));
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
