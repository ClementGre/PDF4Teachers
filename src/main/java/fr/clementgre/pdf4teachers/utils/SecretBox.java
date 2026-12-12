package fr.clementgre.pdf4teachers.utils;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * Encrypts small secrets (API keys) stored in the settings file, with AES-GCM and a random key kept in a separate
 * owner-only file. It protects the secret when the settings file alone is copied, synced or shared;
 * it does not protect against someone who can read both files.
 */
public class SecretBox {

    private static final String PREFIX = "v1:";
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final int KEY_BYTES = 32;

    public static String encrypt(String plain, Path keyFile){
        try{
            byte[] iv = new byte[IV_BYTES];
            new SecureRandom().nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key(keyFile), new GCMParameterSpec(TAG_BITS, iv));
            byte[] encrypted = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            return PREFIX + Base64.getEncoder().encodeToString(ByteBuffer.allocate(iv.length + encrypted.length).put(iv).put(encrypted).array());
        }catch(GeneralSecurityException e){
            throw new IllegalStateException(e);
        }
    }

    /** The secret, or "" if the token is empty, damaged or was made with another key. */
    public static String decrypt(String token, Path keyFile){
        if(token == null || !token.startsWith(PREFIX)) return "";
        try{
            byte[] data = Base64.getDecoder().decode(token.substring(PREFIX.length()));
            if(data.length <= IV_BYTES) return "";
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key(keyFile), new GCMParameterSpec(TAG_BITS, data, 0, IV_BYTES));
            return new String(cipher.doFinal(data, IV_BYTES, data.length - IV_BYTES), StandardCharsets.UTF_8);
        }catch(GeneralSecurityException | IllegalArgumentException e){
            return "";
        }
    }

    private static SecretKey key(Path keyFile) throws GeneralSecurityException {
        try{
            if(Files.exists(keyFile)){
                byte[] stored = Files.readAllBytes(keyFile);
                if(stored.length == KEY_BYTES) return new SecretKeySpec(stored, "AES");
                // Damaged (empty or cut short): start over; secrets encrypted with it cannot be read back anyway
                Files.delete(keyFile);
            }
            KeyGenerator generator = KeyGenerator.getInstance("AES");
            generator.init(256);
            SecretKey key = generator.generateKey();
            Path folder = keyFile.toAbsolutePath().getParent();
            Files.createDirectories(folder);
            // Owner-only from creation, so the key is never readable by others, even briefly (POSIX systems;
            // on Windows the user's profile folder already restricts access)
            if(Files.getFileStore(folder).supportsFileAttributeView("posix"))
                Files.createFile(keyFile, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
            Files.write(keyFile, key.getEncoded());
            return key;
        }catch(IOException e){
            throw new UncheckedIOException(e);
        }
    }
}
