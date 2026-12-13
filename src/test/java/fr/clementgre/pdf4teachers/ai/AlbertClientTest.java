package fr.clementgre.pdf4teachers.ai;

import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class AlbertClientTest {

    @Test
    void tellsTheWaitThenRetriesAfterA429() throws Exception {
        com.sun.net.httpserver.HttpServer server = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        int[] calls = {0};
        server.createContext("/v1/chat/completions", exchange -> {
            boolean refuse = calls[0]++ == 0;
            byte[] body = (refuse ? "{}" : "{\"choices\":[{\"message\":{\"content\":\"ok\"}}]}").getBytes();
            if(refuse) exchange.getResponseHeaders().add("Retry-After", "1");
            exchange.sendResponseHeaders(refuse ? 429 : 200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try{
            AlbertClient client = new AlbertClient("http://127.0.0.1:" + server.getAddress().getPort() + "/v1", "m", "");
            List<String> waits = new java.util.ArrayList<>();
            client.setOnRateLimit((wait, retry, retries) -> waits.add(wait.toSeconds() + " " + retry + "/" + retries));
            assertEquals("ok", client.complete("s", "u", List.of()));
            assertEquals(List.of("1 1/3"), waits);
        }finally{
            server.stop(0);
        }
    }

    @Test
    void waitsWhatRetryAfterSaysWithinLimits(){
        assertEquals(java.time.Duration.ofSeconds(30), AlbertClient.retryDelay("30"));
        assertEquals(java.time.Duration.ofSeconds(60), AlbertClient.retryDelay(null));
        assertEquals(java.time.Duration.ofSeconds(60), AlbertClient.retryDelay("Wed, 21 Oct 2026 07:28:00 GMT"));
        assertEquals(java.time.Duration.ofSeconds(300), AlbertClient.retryDelay("9999"));
        assertEquals(java.time.Duration.ofSeconds(1), AlbertClient.retryDelay("0"));
    }

    @Test
    void bodyHasModelTextAndImages(){
        Map<?, ?> body = new Yaml().load(AlbertClient.buildBody("m", "sys", "usr", List.of(new byte[]{1, 2})));
        assertEquals("m", body.get("model"));
        List<?> messages = (List<?>) body.get("messages");
        assertEquals("sys", ((Map<?, ?>) messages.get(0)).get("content"));
        List<?> parts = (List<?>) ((Map<?, ?>) messages.get(1)).get("content");
        assertEquals("usr", ((Map<?, ?>) parts.get(0)).get("text"));
        Map<?, ?> imageUrl = (Map<?, ?>) ((Map<?, ?>) parts.get(1)).get("image_url");
        assertEquals("data:image/jpeg;base64,AQI=", imageUrl.get("url"));
    }
    
    @Test
    void sendsTheKeyAsBearer() throws Exception {
        var request = new AlbertClient("https://api.example.org/v1", "m", "k-123").request("{}");
        assertEquals("Bearer k-123", request.headers().firstValue("Authorization").orElse(null));
        assertTrue(new AlbertClient("http://127.0.0.1:8080/v1", "m", "").request("{}").headers().firstValue("Authorization").isEmpty());
    }
    
    @Test
    void refusesToSendAKeyOverPlainHttpToAnotherMachine(){
        assertThrows(IOException.class, () -> new AlbertClient("http://ai.example.org/v1", "m", "k").request("{}"));
        assertDoesNotThrow(() -> new AlbertClient("http://localhost:11434/v1", "m", "k").request("{}"));
        assertDoesNotThrow(() -> new AlbertClient("http://ai.example.org/v1", "m", "").request("{}"));
    }
    
    @Test
    void classifiesServiceErrors(){
        assertEquals(AlbertClient.ServiceException.Kind.AUTH, kindOf(() -> AlbertClient.extractContent(401, "{\"detail\":\"Invalid API key.\"}")));
        assertEquals(AlbertClient.ServiceException.Kind.AUTH, kindOf(() -> AlbertClient.extractContent(403, "")));
        assertEquals(AlbertClient.ServiceException.Kind.NOT_FOUND, kindOf(() -> AlbertClient.extractContent(404, "")));
        assertEquals(AlbertClient.ServiceException.Kind.OTHER, kindOf(() -> AlbertClient.extractContent(500, "")));
        assertEquals(AlbertClient.ServiceException.Kind.BAD_URL, kindOf(() -> new AlbertClient("albert.example.org/v1", "m", "").request("{}")));
        assertEquals(AlbertClient.ServiceException.Kind.BAD_URL, kindOf(() -> new AlbertClient("ftp://albert.example.org/v1", "m", "").request("{}")));
        assertEquals(AlbertClient.ServiceException.Kind.INSECURE_KEY, kindOf(() -> new AlbertClient("http://ai.example.org/v1", "m", "k").request("{}")));
    }
    
    private interface Call {
        void run() throws Exception;
    }
    
    private static AlbertClient.ServiceException.Kind kindOf(Call call){
        AlbertClient.ServiceException e = assertThrows(AlbertClient.ServiceException.class, call::run);
        return e.kind();
    }
    
    @Test
    void detectsUnencryptedRemoteAddresses(){
        assertTrue(AlbertClient.isUnencryptedRemote("http://192.168.1.20:8080/v1"));
        assertFalse(AlbertClient.isUnencryptedRemote("http://127.0.0.1:8080/v1"));
        assertFalse(AlbertClient.isUnencryptedRemote("http://localhost:11434/v1"));
        assertFalse(AlbertClient.isUnencryptedRemote("https://albert.api.etalab.gouv.fr/v1"));
        assertFalse(AlbertClient.isUnencryptedRemote("not an url"));
    }
    
    @Test
    void unknownHostIsUnreachable(){
        assertEquals(AlbertClient.ServiceException.Kind.UNREACHABLE,
                kindOf(() -> new AlbertClient("https://no-such-host.invalid/v1", "m", "").complete("s", "u", List.of())));
    }
    
    @Test
    void extractsAssistantContent() throws Exception {
        assertEquals("ok", AlbertClient.extractContent(200, "{\"choices\":[{\"message\":{\"content\":\"ok\"}}]}"));
    }
    
    @Test
    void unreachableServerNamesTheAddress() throws Exception {
        int port;
        try(java.net.ServerSocket socket = new java.net.ServerSocket(0)){
            port = socket.getLocalPort(); // free port, closed again: nothing listens there
        }
        String url = "http://127.0.0.1:" + port + "/v1";
        IOException e = assertThrows(IOException.class, () -> new AlbertClient(url, "m", "").complete("s", "u", List.of()));
        assertNotNull(e.getMessage());
        assertTrue(e.getMessage().contains(url));
        assertEquals(AlbertClient.ServiceException.Kind.UNREACHABLE, ((AlbertClient.ServiceException) e).kind());
    }
    
    @Test
    void errorStatusCarriesBody(){
        IOException e = assertThrows(IOException.class, () -> AlbertClient.extractContent(404, "{\"detail\":\"Model not found\"}"));
        assertTrue(e.getMessage().contains("404"));
        assertTrue(e.getMessage().contains("Model not found"));
    }
}
