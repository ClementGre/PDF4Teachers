package fr.clementgre.pdf4teachers.ai;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Prompts sent to the model, kept as text files in the resources (prompts/ next to this class) to be edited without touching code. */
class Prompts {
    
    static String load(String name){
        try(InputStream in = Prompts.class.getResourceAsStream("prompts/" + name)){
            if(in == null) throw new IllegalStateException("Missing prompt file: prompts/" + name);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).stripTrailing();
        }catch(IOException e){
            throw new UncheckedIOException(e);
        }
    }
    
    /** The prompt with each {key} replaced by its value, in one pass: a value that contains "{key}" is left as is. */
    static String load(String name, Map<String, String> values){
        return PLACEHOLDER.matcher(load(name)).replaceAll(match -> Matcher.quoteReplacement(values.getOrDefault(match.group(1), match.group())));
    }
    
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{(\\w+)}");
}
