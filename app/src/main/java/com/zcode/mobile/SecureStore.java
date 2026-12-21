package com.zcode.mobile;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.MessageDigest;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** AES-GCM шифрование локальных секретов ключом Android Keystore. */
final class SecureStore {

    private static final String KEYSTORE = "AndroidKeyStore";
    private static final String KEY_ALIAS = "zcode_mobile_secrets_v1";
    private static final String PREFIX = "v1:";
    private static final int IV_SIZE_BYTES = 12;
    private static final int GCM_TAG_BITS = 128;
    private static final char[] HEX = "0123456789abcdef".toCharArray();

    private SecureStore() {
    }

    static boolean isEncrypted(String value) {
        return value != null && value.startsWith(PREFIX);
    }

    static String encrypt(String plainText) throws GeneralSecurityException {
        if (plainText == null) {
            return null;
        }
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey());
        byte[] iv = cipher.getIV();
        if (iv.length != IV_SIZE_BYTES) {
            throw new GeneralSecurityException("Неожиданный размер IV");
        }
        byte[] encrypted = cipher.doFinal(plainText.getBytes(StandardCharsets.UTF_8));
        byte[] payload = new byte[iv.length + encrypted.length];
        System.arraycopy(iv, 0, payload, 0, iv.length);
        System.arraycopy(encrypted, 0, payload, iv.length, encrypted.length);
        return PREFIX + Base64.encodeToString(payload, Base64.NO_WRAP);
    }

    /**
     * Legacy plaintext возвращается для последующей миграции. Ошибка ciphertext
     * выбрасывается наружу: нельзя принять повреждённые секреты за пустое хранилище.
     */
    static String decrypt(String storedValue) throws GeneralSecurityException {
        if (storedValue == null) {
            return null;
        }
        if (!isEncrypted(storedValue)) {
            return storedValue;
        }
        try {
            byte[] payload = Base64.decode(storedValue.substring(PREFIX.length()), Base64.NO_WRAP);
            if (payload.length <= IV_SIZE_BYTES + GCM_TAG_BITS / 8) {
                throw new GeneralSecurityException("Слишком короткий ciphertext");
            }
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(),
                    new GCMParameterSpec(GCM_TAG_BITS, payload, 0, IV_SIZE_BYTES));
            byte[] plain = cipher.doFinal(payload, IV_SIZE_BYTES, payload.length - IV_SIZE_BYTES);
            return new String(plain, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            throw new GeneralSecurityException("Повреждённое зашифрованное значение", e);
        }
    }

    /** Необратимый локальный идентификатор; исходный sid в имени ключа не сохраняется. */
    static String keyHash(String value) {
        try {
            byte[] bytes = MessageDigest.getInstance("SHA-256")
                    .digest((value == null ? "" : value).getBytes(StandardCharsets.UTF_8));
            char[] result = new char[bytes.length * 2];
            for (int i = 0; i < bytes.length; i++) {
                int b = bytes[i] & 0xff;
                result[i * 2] = HEX[b >>> 4];
                result[i * 2 + 1] = HEX[b & 0x0f];
            }
            return new String(result);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("SHA-256 недоступен", e);
        }
    }

    private static SecretKey getOrCreateKey() throws GeneralSecurityException {
        try {
            KeyStore keyStore = KeyStore.getInstance(KEYSTORE);
            keyStore.load(null);
            java.security.Key existing = keyStore.getKey(KEY_ALIAS, null);
            if (existing instanceof SecretKey) {
                return (SecretKey) existing;
            }
            if (existing != null) {
                throw new GeneralSecurityException("Ключ имеет неожиданный тип");
            }
            KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE);
            generator.init(new KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .setRandomizedEncryptionRequired(true)
                    .build());
            return generator.generateKey();
        } catch (IOException e) {
            throw new GeneralSecurityException("Android Keystore недоступен", e);
        }
    }
}
