package fr.clementgre.pdf4teachers.utils;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;

import static org.junit.jupiter.api.Assertions.*;

class SecretBoxTest {
    
    @Test
    void roundTrips(@TempDir Path dir){
        Path key = dir.resolve("secret.key");
        String token = SecretBox.encrypt("sk-abc123", key);
        assertFalse(token.contains("sk-abc123"));
        assertEquals("sk-abc123", SecretBox.decrypt(token, key));
    }
    
    @Test
    void encryptsDifferentlyEachTime(@TempDir Path dir){
        Path key = dir.resolve("secret.key");
        assertNotEquals(SecretBox.encrypt("same", key), SecretBox.encrypt("same", key));
    }
    
    @Test
    void anotherKeyCannotDecrypt(@TempDir Path dir){
        String token = SecretBox.encrypt("sk-abc123", dir.resolve("a.key"));
        assertEquals("", SecretBox.decrypt(token, dir.resolve("b.key")));
    }
    
    @Test
    void garbageGivesEmpty(@TempDir Path dir){
        assertEquals("", SecretBox.decrypt("not a token", dir.resolve("secret.key")));
        assertEquals("", SecretBox.decrypt("", dir.resolve("secret.key")));
    }
    
    @Test
    void replacesATruncatedKeyFile(@TempDir Path dir) throws Exception {
        Path key = dir.resolve("secret.key");
        Files.write(key, new byte[5]);
        String token = SecretBox.encrypt("sk-abc123", key);
        assertEquals(32, Files.size(key));
        assertEquals("sk-abc123", SecretBox.decrypt(token, key));
    }
    
    @Test
    void keyFileIsOwnerOnly(@TempDir Path dir) throws Exception {
        Path key = dir.resolve("secret.key");
        SecretBox.encrypt("x", key);
        if(Files.getFileStore(key).supportsFileAttributeView("posix"))
            assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(key)));
    }
}
