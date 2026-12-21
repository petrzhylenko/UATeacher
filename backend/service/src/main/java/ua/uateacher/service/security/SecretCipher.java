package ua.uateacher.service.security;

import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import ua.uateacher.service.config.properties.AuthProperties;

/**
 * AES-256-GCM for small secrets at rest (TOTP secrets, ARCH-05 §5.1). Stored form: 12-byte IV, then the
 * ciphertext with its tag. Without a configured key every use fails, so nothing is ever stored in the clear.
 */
@Component
public class SecretCipher {
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final SecretKey key;

    public SecretCipher(AuthProperties props) {
        if (StringUtils.hasText(props.totpKey())) {
            byte[] raw = Base64.getDecoder().decode(props.totpKey().trim());
            if (raw.length != 32) throw new IllegalStateException("uat.auth.totp-key must be 32 bytes (base64)");
            key = new SecretKeySpec(raw, "AES");
        } else key = null;
    }

    public byte[] encrypt(byte[] plain) {
        try {
            byte[] iv = new byte[IV_BYTES];
            RANDOM.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, requireKey(), new GCMParameterSpec(TAG_BITS, iv));
            byte[] sealed = cipher.doFinal(plain);
            return ByteBuffer.allocate(IV_BYTES + sealed.length)
                    .put(iv)
                    .put(sealed)
                    .array();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Encryption failed", e);
        }
    }

    public byte[] decrypt(byte[] stored) {
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, requireKey(), new GCMParameterSpec(TAG_BITS, stored, 0, IV_BYTES));
            return cipher.doFinal(stored, IV_BYTES, stored.length - IV_BYTES);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Decryption failed", e);
        }
    }

    private SecretKey requireKey() {
        if (key == null) throw new IllegalStateException("uat.auth.totp-key is not configured");
        return key;
    }
}
