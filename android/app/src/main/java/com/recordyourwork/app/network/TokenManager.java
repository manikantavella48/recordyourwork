package com.recordyourwork.app.network;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import com.recordyourwork.app.BuildConfig;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

public class TokenManager {

    private static final String PREF_NAME = "ryw_secure_prefs";
    private static final String KEY_ALIAS = "ryw_token_aes_key";
    private static final String ANDROID_KEYSTORE = "AndroidKeyStore";
    private static final String KEY_ACCESS = "access_token";
    private static final String KEY_REFRESH = "refresh_token";
    private static final String KEY_USER_NAME = "user_name";
    private static final String KEY_TIMEZONE = "user_timezone";
    private static final String KEY_USER_ROLE = "user_role";
    private static final String KEY_DEPT_LABEL = "user_dept_label";
    private static final String KEY_BASE_URL = "api_base_url";

    private final SharedPreferences prefs;

    public TokenManager(Context context) {
        this.prefs = context.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    public void saveTokens(String accessToken, String refreshToken, String fullName, String timezone) {
        prefs.edit()
                .putString(KEY_ACCESS, encryptValue(accessToken))
                .putString(KEY_REFRESH, encryptValue(refreshToken))
                .putString(KEY_USER_NAME, fullName)
                .putString(KEY_TIMEZONE, timezone != null ? timezone : "Asia/Kolkata")
                .apply();
    }

    public void saveUserContext(String role, String departmentCode, String departmentName) {
        String normRole = role != null && !"USER".equalsIgnoreCase(role.trim())
                ? role.trim().toUpperCase()
                : "FACULTY";
        String deptLabel = "";
        if (departmentCode != null && !departmentCode.trim().isEmpty()) {
            deptLabel = departmentName != null && !departmentName.trim().isEmpty()
                    ? departmentCode.trim() + " — " + departmentName.trim()
                    : departmentCode.trim();
        }
        prefs.edit()
                .putString(KEY_USER_ROLE, normRole)
                .putString(KEY_DEPT_LABEL, deptLabel)
                .apply();
    }

    public String getRole() {
        return prefs.getString(KEY_USER_ROLE, "FACULTY");
    }

    public String getDepartmentLabel() {
        return prefs.getString(KEY_DEPT_LABEL, "");
    }

    public String getAccessToken() {
        return decryptValue(prefs.getString(KEY_ACCESS, null));
    }

    public String getRefreshToken() {
        return decryptValue(prefs.getString(KEY_REFRESH, null));
    }

    public String getUserName() {
        return prefs.getString(KEY_USER_NAME, "User");
    }

    public String getTimezone() {
        return prefs.getString(KEY_TIMEZONE, "Asia/Kolkata");
    }

    public void setTimezone(String timezone) {
        prefs.edit().putString(KEY_TIMEZONE, timezone).apply();
    }

    public void setApiBaseUrl(String baseUrl) {
        if (baseUrl != null && !baseUrl.trim().isEmpty()) {
            String normalized = baseUrl.trim().endsWith("/") ? baseUrl.trim() : baseUrl.trim() + "/";
            prefs.edit().putString(KEY_BASE_URL, normalized).apply();
        }
    }

    public String getApiBaseUrl() {
        return prefs.getString(KEY_BASE_URL, BuildConfig.API_BASE_URL);
    }

    public void clear() {
        String baseUrl = getApiBaseUrl();
        prefs.edit().clear().putString(KEY_BASE_URL, baseUrl).apply();
    }

    private SecretKey getOrCreateSecretKey() throws Exception {
        KeyStore ks = KeyStore.getInstance(ANDROID_KEYSTORE);
        ks.load(null);
        if (!ks.containsAlias(KEY_ALIAS)) {
            KeyGenerator kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE);
            kg.init(new KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT
            )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build());
            return kg.generateKey();
        }
        return ((KeyStore.SecretKeyEntry) ks.getEntry(KEY_ALIAS, null)).getSecretKey();
    }

    private String encryptValue(String plain) {
        if (plain == null) return null;
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey());
            byte[] iv = cipher.getIV();
            byte[] encrypted = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            return Base64.encodeToString(iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(encrypted, Base64.NO_WRAP);
        } catch (Exception ex) {
            return plain;
        }
    }

    private String decryptValue(String stored) {
        if (stored == null) return null;
        int sep = stored.indexOf(':');
        if (sep <= 0) return stored;
        try {
            byte[] iv = Base64.decode(stored.substring(0, sep), Base64.NO_WRAP);
            byte[] cipherBytes = Base64.decode(stored.substring(sep + 1), Base64.NO_WRAP);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), new GCMParameterSpec(128, iv));
            return new String(cipher.doFinal(cipherBytes), StandardCharsets.UTF_8);
        } catch (Exception ex) {
            return null;
        }
    }
}
