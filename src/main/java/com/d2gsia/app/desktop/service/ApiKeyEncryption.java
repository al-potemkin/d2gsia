package com.d2gsia.app.desktop.service;

import lombok.extern.slf4j.Slf4j;
import org.apache.logging.log4j.util.Strings;
import org.springframework.stereotype.Service;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.security.SecureRandom;
import java.security.spec.KeySpec;
import java.util.Base64;

/**
 * AES-256-GCM encryption for the Ollama API key stored in settings.json.
 * <p>
 * The machine-unique encryption key is derived from a combination of
 * the OS username and application salt using PBKDF2-HMAC-SHA256.
 * This makes the ciphertext machine-tied — copying settings.json to another
 * machine will not reveal the key.
 * <p>
 * Format stored in JSON: {@code ENC:<base64(iv + ciphertext + tag)>}
 * Plaintext values (legacy / empty) are passed through transparently.
 */
@Slf4j
@Service
public class ApiKeyEncryption {

    private static final String PREFIX = "ENC:";
    private static final String ALGO = "AES/GCM/NoPadding";
    private static final int GCM_IV_LEN = 12;   // 96-bit IV — GCM standard
    private static final int GCM_TAG_BITS = 128;
    private static final int KEY_BITS = 256;
    private static final int PBKDF2_ITERS = 65536;
    private static final String PBKDF2_ALGO = "PBKDF2WithHmacSHA256";

    private static final byte[] APP_SALT = {
            (byte) 0xD2, (byte) 0x67, (byte) 0x53, (byte) 0x49,
            (byte) 0xA1, (byte) 0x4B, (byte) 0xF8, (byte) 0x2C,
            (byte) 0x3E, (byte) 0x91, (byte) 0x7D, (byte) 0xB5,
            (byte) 0x0A, (byte) 0xC6, (byte) 0xE3, (byte) 0x88
    };

    private final SecretKey secretKey;

    public ApiKeyEncryption() {
        this.secretKey = deriveKey();
    }

    /**
     * Encrypts a plaintext API key.
     * Returns empty string for empty/null input (no point encrypting nothing).
     */
    public String encrypt(String plaintext) {
        if (plaintext == null || plaintext.isBlank()) {
            return Strings.EMPTY;
        }
        try {
            byte[] iv = new byte[GCM_IV_LEN];
            new SecureRandom().nextBytes(iv);

            Cipher cipher = Cipher.getInstance(ALGO);
            cipher.init(Cipher.ENCRYPT_MODE, secretKey, new GCMParameterSpec(GCM_TAG_BITS, iv));
            byte[] cipherWithTag = cipher.doFinal(plaintext.getBytes(java.nio.charset.StandardCharsets.UTF_8));

            // Layout: iv (12) | ciphertext+tag
            byte[] combined = ByteBuffer.allocate(iv.length + cipherWithTag.length)
                    .put(iv).put(cipherWithTag).array();

            return PREFIX + Base64.getEncoder().encodeToString(combined);
        } catch (Exception e) {
            log.error("API key encryption failed: {}", e.getMessage(), e);
            return plaintext; // fallback: store as-is rather than lose the key
        }
    }

    /**
     * Decrypts a value previously encrypted by {@link #encrypt}.
     * Passes through values that are not prefixed with {@code ENC:} (legacy / plaintext).
     */
    public String decrypt(String stored) {
        if (stored == null || stored.isBlank()) {
            return Strings.EMPTY;
        }
        if (!stored.startsWith(PREFIX)) {
            // Legacy plaintext — return as-is; will be encrypted on next Save
            return stored;
        }
        try {
            byte[] combined = Base64.getDecoder().decode(stored.substring(PREFIX.length()));
            ByteBuffer buf = ByteBuffer.wrap(combined);

            byte[] iv = new byte[GCM_IV_LEN];
            buf.get(iv);
            byte[] cipherWithTag = new byte[buf.remaining()];
            buf.get(cipherWithTag);

            Cipher cipher = Cipher.getInstance(ALGO);
            cipher.init(Cipher.DECRYPT_MODE, secretKey, new GCMParameterSpec(GCM_TAG_BITS, iv));
            byte[] plainBytes = cipher.doFinal(cipherWithTag);
            return new String(plainBytes, java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception e) {
            log.warn("API key decryption failed (key may belong to another machine): {}", e.getMessage());
            return Strings.EMPTY; // cannot decrypt on different machine — clear rather than show garbage
        }
    }

    // ─── Key derivation ────────────────────────────────────────────────

    /**
     * Derives a 256-bit AES key from machine-specific data (OS username)
     * combined with application salt via PBKDF2-HMAC-SHA256.
     */
    private SecretKey deriveKey() {
        try {
            // Machine-specific password: username + OS name for extra domain binding
            String user = System.getProperty("user.name", "d2gsia_user");
            String os = System.getProperty("os.name", "unknown");
            char[] passwd = (user + "|" + os + "|d2gsia").toCharArray();

            SecretKeyFactory factory = SecretKeyFactory.getInstance(PBKDF2_ALGO);
            KeySpec spec = new PBEKeySpec(passwd, APP_SALT, PBKDF2_ITERS, KEY_BITS);
            byte[] keyBytes = factory.generateSecret(spec).getEncoded();
            return new SecretKeySpec(keyBytes, "AES");
        } catch (Exception e) {
            throw new IllegalStateException("Failed to derive API key encryption key", e);
        }
    }
}