package fr.clementgre.pdf4teachers.ai;

import fr.clementgre.pdf4teachers.document.editions.elements.Element;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.error.YAMLException;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** The model answer: per grade scale line id, the grade (within [0, total]), the answer position and a remark. */
public record GradingResponse(Map<Integer, Double> grades, Map<Integer, Position> positions, Map<Integer, String> remarks,
                              String appreciation, Map<Integer, Qcm> qcms) {

    /** A multiple choice line: letters read, expected letters, points for right, wrong and blank answers. */
    public record Qcm(Map<Integer, String> read, Map<Integer, String> expected, double right, double wrong, double blank) {

        /** A question whose two readings differ is doubtful and counted wrong. */
        double points(Map<Integer, String> second){
            double points = 0;
            for(int question : expected.keySet()){
                String answer = read.getOrDefault(question, "");
                if(isDoubtful(question, second)) points += wrong;
                else if(answer.isEmpty()) points += blank;
                else points += answer.equals(expected.get(question)) ? right : wrong;
            }
            return points;
        }

        /** "1A ✓  2B/D ?  3C ✗ A": letter read, check or cross, right letter when wrong. */
        String remark(Map<Integer, String> second){
            List<String> marks = new ArrayList<>();
            for(int question : expected.keySet()){
                String answer = read.getOrDefault(question, "");
                String shown = answer.isEmpty() ? "-" : answer;
                if(isDoubtful(question, second)){
                    String other = second.get(question).trim().toUpperCase();
                    marks.add(question + shown + "/" + (other.isEmpty() ? "-" : other) + " ?");
                }else if(!answer.isEmpty() && answer.equals(expected.get(question))) marks.add(question + shown + " ✓");
                else marks.add(question + shown + " ✗ " + expected.get(question));
            }
            return String.join("  ", marks);
        }

        private boolean isDoubtful(int question, Map<Integer, String> second){
            return second.containsKey(question) && !second.get(question).trim().equalsIgnoreCase(read.getOrDefault(question, ""));
        }
    }

    /** Grades and remarks of the multiple choice lines redone with letters read again, which replace the first ones. */
    public GradingResponse withReading(Map<Integer, Map<Integer, String>> letters, Map<Integer, Double> totals){
        Map<Integer, Qcm> newQcms = new HashMap<>(qcms);
        letters.forEach((id, read) -> {
            Qcm qcm = qcms.get(id);
            if(qcm != null) newQcms.put(id, new Qcm(letters(read), qcm.expected(), qcm.right(), qcm.wrong(), qcm.blank()));
        });
        return new GradingResponse(grades, positions, remarks, appreciation, newQcms).withSecondReading(Map.of(), totals);
    }

    /** Grades and remarks of the multiple choice lines redone with a second reading of their letters. */
    public GradingResponse withSecondReading(Map<Integer, Map<Integer, String>> letters, Map<Integer, Double> totals){
        Map<Integer, Double> newGrades = new HashMap<>(grades);
        Map<Integer, String> newRemarks = new HashMap<>(remarks);
        qcms.forEach((id, qcm) -> {
            Map<Integer, String> second = letters.getOrDefault(id, Map.of());
            newGrades.put(id, Math.max(0, Math.min(totals.get(id), qcm.points(second))));
            newRemarks.put(id, qcm.remark(second));
        });
        return new GradingResponse(newGrades, positions, newRemarks, appreciation, qcms);
    }

    /** {"qcm": {"<id>": {"1": "A", ...}}}: letters read for each multiple choice line. */
    public static Map<Integer, Map<Integer, String>> parseLetters(String modelText){
        Map<Integer, Map<Integer, String>> letters = new HashMap<>();
        if(loadJson(modelText).get("qcm") instanceof Map<?, ?> items){
            for(Map.Entry<?, ?> entry : items.entrySet()){
                Integer id = toId(entry.getKey());
                if(id != null && entry.getValue() instanceof Map<?, ?> read) letters.put(id, letters(read));
            }
        }
        return letters;
    }

    /** Page (from 0), start x and y, end x (NaN if unknown), as fractions of the page size. */
    public record Position(int page, double x, double y, double end) {
        /** Left of the answer, at least 1 % from the edge. */
        public int beforeStartX(double widthGrid){
            return (int) Math.max(Element.GRID_WIDTH * 0.01, x * Element.GRID_WIDTH - widthGrid - Element.GRID_WIDTH * 0.005);
        }
        /** After the answer, before 99 % of the width. */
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
                // Read on the 0-100 rulers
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
        Map<Integer, Qcm> qcms = new HashMap<>();
        if(map.get("qcm") instanceof Map<?, ?> items){
            for(Map.Entry<?, ?> entry : items.entrySet()){
                Integer id = toId(entry.getKey());
                Qcm qcm = entry.getValue() instanceof Map<?, ?> data ? qcm(data) : null;
                if(id == null || !totals.containsKey(id) || qcm == null) continue;
                qcms.put(id, qcm);
                grades.put(id, Math.max(0, Math.min(totals.get(id), qcm.points(Map.of()))));
                remarks.put(id, qcm.remark(Map.of()));
            }
        }
        Object appreciation = map.get("appreciation");
        return new GradingResponse(grades, positions, remarks, appreciation == null ? "" : appreciation.toString().trim(), qcms);
    }

    /** The model reads the letters, the code counts. Null without the full rule: the model's grade stays. */
    private static Qcm qcm(Map<?, ?> data){
        Double right = toDouble(data.get("bonne"));
        Double wrong = toDouble(data.get("fausse"));
        Double blank = toDouble(data.get("vide"));
        if(right == null || wrong == null || blank == null || !(data.get("attendues") instanceof Map<?, ?> expected)) return null;
        return new Qcm(letters(data.get("lus") instanceof Map<?, ?> read ? read : Map.of()), letters(expected), right, wrong, blank);
    }

    /** Question number to upper case letter ("" when blank), sorted by question. */
    private static Map<Integer, String> letters(Map<?, ?> raw){
        Map<Integer, String> letters = new TreeMap<>();
        for(Map.Entry<?, ?> entry : raw.entrySet()){
            Integer question = toId(entry.getKey());
            if(question != null) letters.put(question, entry.getValue() == null ? "" : entry.getValue().toString().trim().toUpperCase());
        }
        return letters;
    }

    private static double clamp01(double value){
        return Math.max(0, Math.min(1, value));
    }

    /** The JSON object in the answer, even inside text or code fences. */
    static Map<?, ?> loadJson(String modelText){
        int start = modelText.indexOf('{');
        int end = modelText.lastIndexOf('}');
        if(start == -1 || end < start) throw new IllegalArgumentException("No JSON object in the model answer: " + modelText);

        // Read as YAML with SnakeYAML; YAML refuses tabs
        Object root;
        try{
            String json = modelText.substring(start, end + 1).replace('\t', ' ')
                    // "0": 1,5 would be split in two by YAML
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

    /** A finite number ("1,5" accepted), or null. */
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
