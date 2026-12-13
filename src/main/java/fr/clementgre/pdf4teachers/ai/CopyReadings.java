package fr.clementgre.pdf4teachers.ai;

import fr.clementgre.pdf4teachers.document.editions.Edition;
import org.yaml.snakeyaml.DumperOptions;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

/** What was read on a copy, by grade scale line path, kept in a file next to the copy's edit file. */
public final class CopyReadings {

    /** page is -1 when the position is unknown; top and bottom are fractions of the page height. */
    public record Entry(String text, int page, double top, double bottom) {}

    private CopyReadings(){}

    // shortcut: renaming or moving the copy leaves its reading orphaned; look into it if teachers complain.
    public static File fileFor(File pdf){
        return Edition.getSideFile(pdf, ".lecture.yml");
    }

    public static void save(File file, Map<String, Entry> byPath) throws IOException {
        Map<String, Object> data = new TreeMap<>();
        byPath.forEach((path, e) -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("texte", e.text());
            item.put("page", e.page());
            item.put("haut", e.top());
            item.put("bas", e.bottom());
            data.put(path, item);
        });
        DumperOptions options = new DumperOptions();
        options.setDefaultFlowStyle(DumperOptions.FlowStyle.AUTO);
        if(file.getParentFile() != null) Files.createDirectories(file.getParentFile().toPath());
        Files.writeString(file.toPath(), new Yaml(options).dump(data), StandardCharsets.UTF_8);
    }

    /** Empty if the file is missing or unreadable. */
    public static Map<String, Entry> load(File file){
        Map<String, Entry> result = new LinkedHashMap<>();
        try{
            Object root = new Yaml(new SafeConstructor(new LoaderOptions())).load(Files.readString(file.toPath(), StandardCharsets.UTF_8));
            if(!(root instanceof Map<?, ?> map)) return result;
            for(Map.Entry<?, ?> item : map.entrySet()){
                if(!(item.getValue() instanceof Map<?, ?> v)) continue;
                result.put(String.valueOf(item.getKey()), new Entry(String.valueOf(v.get("texte")),
                        ((Number) v.get("page")).intValue(), ((Number) v.get("haut")).doubleValue(), ((Number) v.get("bas")).doubleValue()));
            }
        }catch(IOException | RuntimeException e){
            result.clear();
        }
        return result;
    }
}
