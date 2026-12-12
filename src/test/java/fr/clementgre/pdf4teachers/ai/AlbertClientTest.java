package fr.clementgre.pdf4teachers.ai;

import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class AlbertClientTest {
    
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
    }
    
    @Test
    void errorStatusCarriesBody(){
        IOException e = assertThrows(IOException.class, () -> AlbertClient.extractContent(404, "{\"detail\":\"Model not found\"}"));
        assertTrue(e.getMessage().contains("404"));
        assertTrue(e.getMessage().contains("Model not found"));
    }
}
