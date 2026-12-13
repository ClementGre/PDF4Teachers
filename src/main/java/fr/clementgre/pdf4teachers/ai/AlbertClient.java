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

/** Calls an OpenAI-compatible chat completions API. */
public class AlbertClient {

    // llm-proxy may wait for the rate limit, then gives Albert 300 s
    private static final Duration TIMEOUT = Duration.ofMinutes(10);

    private final String baseUrl;
    private final String model;
    private final String apiKey;

    /** apiKey may be empty (llm-proxy, Ollama). */
    public AlbertClient(String baseUrl, String model, String apiKey){
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.model = model;
        this.apiKey = apiKey == null ? "" : apiKey.trim();
    }

    // Albert called directly answers 429 once the per minute quota is used
    private static final int RATE_LIMIT_RETRIES = 3;

    /** Told before each wait after an HTTP 429. retry goes from 1 to retries. Called from the calling thread. */
    public interface RateLimitListener {
        void waiting(Duration wait, int retry, int retries);
    }
    private RateLimitListener onRateLimit = (wait, retry, retries) -> {};

    public void setOnRateLimit(RateLimitListener listener){
        onRateLimit = listener;
    }

    public String complete(String system, String user, List<byte[]> jpegPages) throws IOException, InterruptedException {
        HttpRequest request = request(buildBody(model, system, user, jpegPages));
        try(HttpClient client = HttpClient.newHttpClient()){
            for(int retry = 0; ; retry++){
                HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                if(response.statusCode() != 429 || retry == RATE_LIMIT_RETRIES) return extractContent(response.statusCode(), response.body());
                Duration wait = retryDelay(response.headers().firstValue("Retry-After").orElse(null));
                onRateLimit.waiting(wait, retry + 1, RATE_LIMIT_RETRIES);
                Thread.sleep(wait.toMillis()); // Interrupted on cancel
            }
        }catch(ConnectException e){
            // The JDK gives no message here
            throw new ServiceException(ServiceException.Kind.UNREACHABLE, "Cannot connect to " + baseUrl, e);
        }
    }

    /** The Retry-After header in seconds, between 1 s and 5 min; 60 s if absent or given as a date. */
    static Duration retryDelay(String retryAfter){
        long seconds = 60;
        if(retryAfter != null){
            try{
                seconds = Long.parseLong(retryAfter.trim());
            }catch(NumberFormatException ignored){}
        }
        return Duration.ofSeconds(Math.max(1, Math.min(300, seconds)));
    }

    /** A failed call, sorted by what the teacher has to fix. */
    public static class ServiceException extends IOException {
        public enum Kind {AUTH, NOT_FOUND, UNREACHABLE, BAD_URL, INSECURE_KEY, OTHER}

        private final Kind kind;

        public ServiceException(Kind kind, String message, Throwable cause){
            super(message, cause);
            this.kind = kind;
        }
        public Kind kind(){
            return kind;
        }
    }

    HttpRequest request(String body) throws IOException {
        URI uri;
        try{
            uri = URI.create(baseUrl + "/chat/completions");
        }catch(IllegalArgumentException e){
            throw new ServiceException(ServiceException.Kind.BAD_URL, "Invalid address: " + baseUrl, e);
        }
        if(!"https".equalsIgnoreCase(uri.getScheme()) && !"http".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null)
            throw new ServiceException(ServiceException.Kind.BAD_URL, "Invalid address: " + baseUrl, null);
        HttpRequest.Builder builder = HttpRequest.newBuilder(uri)
                .timeout(TIMEOUT)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        if(!apiKey.isEmpty()){
            // Never send a key in clear over the network
            if(!"https".equalsIgnoreCase(uri.getScheme()) && !isLoopback(uri.getHost()))
                throw new ServiceException(ServiceException.Kind.INSECURE_KEY, "The API key is only sent over https (or to this computer): " + baseUrl, null);
            builder.header("Authorization", "Bearer " + apiKey);
        }
        return builder.build();
    }

    /** Plain http to another machine. */
    public static boolean isUnencryptedRemote(String url){
        try{
            URI uri = URI.create(url.trim());
            return "http".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null && !isLoopback(uri.getHost());
        }catch(IllegalArgumentException e){
            return false;
        }
    }
    
    private static boolean isLoopback(String host){
        return host != null && (host.equals("localhost") || host.equals("127.0.0.1") || host.equals("::1") || host.equals("[::1]"));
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
        if(status != 200){
            ServiceException.Kind kind = switch(status){
                case 401, 403 -> ServiceException.Kind.AUTH;
                case 404 -> ServiceException.Kind.NOT_FOUND;
                default -> ServiceException.Kind.OTHER;
            };
            throw new ServiceException(kind, "HTTP " + status + " : " + shortBody, null);
        }
        try{
            Map<?, ?> root = new Yaml().load(responseBody.replace('\t', ' '));
            Map<?, ?> message = (Map<?, ?>) ((Map<?, ?>) ((List<?>) root.get("choices")).get(0)).get("message");
            Object content = message.get("content");
            if(content != null) return content.toString();
        }catch(YAMLException | ClassCastException | NullPointerException | IndexOutOfBoundsException ignored){}
        throw new IOException("Unexpected answer (HTTP " + status + ") : " + shortBody);
    }
}
