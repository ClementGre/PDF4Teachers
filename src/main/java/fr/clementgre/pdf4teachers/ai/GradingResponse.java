package fr.clementgre.pdf4teachers.ai;

import fr.clementgre.pdf4teachers.document.editions.elements.Element;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.error.YAMLException;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** The model answer: per grade scale line id, the grade (within [0, total]), the answer position and a remark. */
public record GradingResponse(Map<Integer, Double> grades, Map<Integer, Position> positions, Map<Integer, String> remarks,
                              String appreciation, Map<Integer, Qcm> qcms) {

    /** A multiple choice line: letters read, expected letters, points for right, wrong and blank answers. */
    public record Qcm(Map<Integer, String> read, Map<Integer, String> expected, double right, double wrong, double blank) {
        
        double points(){
            double points = 0;
            for(int question : expected.keySet()){
                String answer = read.getOrDefault(question, "");
                if(answer.isEmpty()) points += blank;
                else points += answer.equals(expected.get(question)) ? right : wrong;
            }
            return points;
        }
        
        /** "1A ✓  3C ✗ (3A)": answer read, check or cross, right answer when wrong. */
        String remark(){
            List<String> marks = new ArrayList<>();
            for(int question : expected.keySet()){
                String answer = read.getOrDefault(question, "");
                if(!answer.isEmpty() && answer.equals(expected.get(question))) marks.add(question + answer + " ✓");
                else marks.add(question + (answer.isEmpty() ? "-" : answer) + " ✗ (" + question + expected.get(question) + ")");
            }
            return String.join("  ", marks);
        }
    }
    
    /** Positions given on the images converted to positions on the pages the images show. */
    public GradingResponse withPagePositions(List<PdfMaterial.ImageArea> areas){
        return withPositions(toPagePositions(positions, areas));
    }
    
    public GradingResponse withPositions(Map<Integer, Position> newPositions){
        return new GradingResponse(grades, newPositions, remarks, appreciation, qcms);
    }
    
    static Map<Integer, Position> toPagePositions(Map<Integer, Position> onImages, List<PdfMaterial.ImageArea> areas){
        Map<Integer, Position> onPages = new HashMap<>();
        onImages.forEach((id, p) -> {
            PdfMaterial.ImageArea area = areas.get(p.page());
            double width = area.right() - area.left();
            onPages.put(id, new Position(area.page(), area.left() + p.x() * width, p.y(), area.left() + p.end() * width, p.bottom()));
        });
        return onPages;
    }
    
    /** Page (from 0), start x and y, end x and bottom y (NaN if unknown), as fractions of the page size. */
    public record Position(int page, double x, double y, double end, double bottom) {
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
        public int bottomY(){
            return (int) (bottom * Element.GRID_HEIGHT);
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
                grades.put(id, Math.max(0, Math.min(totals.get(id), qcm.points())));
                remarks.put(id, qcm.remark());
            }
        }
        Object appreciation = map.get("appreciation");
        return new GradingResponse(grades, parsePositions(map, totals.keySet(), pageCount), remarks, appreciation == null ? "" : appreciation.toString().trim(), qcms);
    }

    /** The "positions" of the model answer, in image numbers from 1 turned into page indexes; unknown ids and unusable positions are dropped. */
    static Map<Integer, Position> parsePositions(Map<?, ?> json, Set<Integer> ids, int pageCount){
        Map<Integer, Position> positions = new HashMap<>();
        if(json.get("positions") instanceof Map<?, ?> items){
            for(Map.Entry<?, ?> entry : items.entrySet()){
                Integer id = toId(entry.getKey());
                if(id == null || !ids.contains(id) || !(entry.getValue() instanceof Map<?, ?> position)) continue;
                Double page = toDouble(position.get("page"));
                Double x = toDouble(position.get("x"));
                Double y = toDouble(position.get("y"));
                if(page == null || x == null || y == null || page != Math.rint(page) || page < 1 || page > pageCount) continue;
                Double end = toDouble(position.get("fin"));
                Double bottom = toDouble(position.get("bas"));
                // Read on the 0-100 rulers
                positions.put(id, new Position(page.intValue() - 1, clamp01(x / 100), clamp01(y / 100), end == null ? Double.NaN : clamp01(end / 100),
                        bottom == null ? Double.NaN : clamp01(bottom / 100)));
            }
        }
        return positions;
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

    static Integer toId(Object key){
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
