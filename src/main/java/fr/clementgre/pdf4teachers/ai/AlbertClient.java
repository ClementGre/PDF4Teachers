package fr.clementgre.pdf4teachers.ai;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonGenerator;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.error.YAMLException;

import java.io.IOException;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.net.ConnectException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;

/** Calls an OpenAI-compatible chat completions endpoint, such as llm-proxy in front of Albert. */
public class AlbertClient {
    
    // llm-proxy already gives Albert 300 s, plus the wait for the rate limit window.
    private static final Duration TIMEOUT = Duration.ofMinutes(10);
    
    private final String baseUrl;
    private final String model;
    
    public AlbertClient(String baseUrl, String model){
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.model = model;
    }
    
    public String complete(String system, String user, List<byte[]> jpegPages) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/chat/completions"))
                .timeout(TIMEOUT)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(buildBody(model, system, user, jpegPages), StandardCharsets.UTF_8))
                .build();
        try(HttpClient client = HttpClient.newHttpClient()){
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            return extractContent(response.statusCode(), response.body());
        }catch(ConnectException e){
            // The JDK gives no message here: name the address so the teacher can check llm-proxy is running.
            throw new IOException("Cannot connect to " + baseUrl, e);
        }
    }
    
    public static String buildBody(String model, String system, String user, List<byte[]> jpegPages){
        StringWriter out = new StringWriter();
        try(JsonGenerator json = new JsonFactory().createGenerator(out)){
            json.writeStartObject();
            json.writeStringField("model", model);
            json.writeArrayFieldStart("messages");
            
            json.writeStartObject();
            json.writeStringField("role", "system");
            json.writeStringField("content", system);
            json.writeEndObject();
            
            json.writeStartObject();
            json.writeStringField("role", "user");
            json.writeArrayFieldStart("content");
            json.writeStartObject();
            json.writeStringField("type", "text");
            json.writeStringField("text", user);
            json.writeEndObject();
            for(byte[] page : jpegPages){
                json.writeStartObject();
                json.writeStringField("type", "image_url");
                json.writeObjectFieldStart("image_url");
                json.writeStringField("url", "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(page));
                json.writeEndObject();
                json.writeEndObject();
            }
            json.writeEndArray();
            json.writeEndObject();
            
            json.writeEndArray();
            json.writeEndObject();
        }catch(IOException e){
            throw new UncheckedIOException(e); // StringWriter does not fail
        }
        return out.toString();
    }
    
    public static String extractContent(int status, String responseBody) throws IOException {
        String shortBody = responseBody.length() > 500 ? responseBody.substring(0, 500) + "..." : responseBody;
        if(status != 200) throw new IOException("HTTP " + status + " : " + shortBody);
        try{
            Map<?, ?> root = new Yaml().load(responseBody.replace('\t', ' '));
            Map<?, ?> message = (Map<?, ?>) ((Map<?, ?>) ((List<?>) root.get("choices")).get(0)).get("message");
            Object content = message.get("content");
            if(content != null) return content.toString();
        }catch(YAMLException | ClassCastException | NullPointerException | IndexOutOfBoundsException ignored){}
        throw new IOException("Unexpected answer (HTTP " + status + ") : " + shortBody);
    }
}
