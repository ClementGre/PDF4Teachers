package fr.clementgre.pdf4teachers.ai;

import fr.clementgre.pdf4teachers.ai.GradingPrompt.ScaleLine;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** What the reading model saw on the copy: the handwriting per grade scale line id, and where each answer starts. */
public record CopyReading(Map<Integer, String> texts, Map<Integer, GradingResponse.Position> positions) {
    
    public static String system(){
        return Prompts.load("reading-system.txt");
    }
    
    public static String user(List<ScaleLine> lines, int imageCount){
        String scale = lines.stream().map(line -> line.id() + " | " + line.path()).collect(Collectors.joining("\n"));
        return Prompts.load("reading-user.txt", Map.of("images", String.valueOf(imageCount), "bareme", scale));
    }
    
    /** Texts of the known ids only; positions are on the images (see withPagePositions). */
    public static CopyReading parse(String modelText, Set<Integer> ids, int imageCount){
        Map<?, ?> map = GradingResponse.loadJson(modelText);
        Map<Integer, String> texts = new HashMap<>();
        if(map.get("lectures") instanceof Map<?, ?> items){
            for(Map.Entry<?, ?> entry : items.entrySet()){
                Integer id = GradingResponse.toId(entry.getKey());
                if(id == null || !ids.contains(id) || entry.getValue() == null) continue;
                String text = entry.getValue().toString().strip();
                if(!text.isEmpty()) texts.put(id, text);
            }
        }
        return new CopyReading(texts, GradingResponse.parsePositions(map, ids, imageCount));
    }
    
    /** Positions given on the images converted to positions on the pages the images show. */
    public CopyReading withPagePositions(List<PdfMaterial.ImageArea> areas){
        return new CopyReading(texts, GradingResponse.toPagePositions(positions, areas));
    }
    
    /** One "id | line | text" per grade scale line, "(rien)" when nothing was read. */
    public String transcript(List<ScaleLine> lines){
        return lines.stream()
                .map(line -> line.id() + " | " + line.path() + " | " + texts.getOrDefault(line.id(), "(rien)").replaceAll("\\R", " / "))
                .collect(Collectors.joining("\n"));
    }
}
