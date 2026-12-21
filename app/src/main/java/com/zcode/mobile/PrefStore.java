package com.zcode.mobile;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.List;

/**
 * Fail-closed хранилище привязок. Секреты шифруются Android Keystore;
 * во внешних Intent и именах Preferences используется только локальный hash ID.
 */
public final class PrefStore {

    private static final String PREFS = "zcode_mobile_prefs";
    private static final String KEY_DEVICES = "paired_devices";
    private static final String KEY_LEGACY_BACKUP = "paired_devices_legacy_encrypted";
    private static final String KEY_LAST_DEVICE = "last_device_id";
    private static final String KEY_STORAGE_ERROR = "storage_error";
    private static final String PREFIX_CRED_STATUS = "cred_status_";
    private static final String PREFIX_CRED_PROBED = "cred_probed_";
    private static final String LEGACY_KEY_URL = "remote_url";
    private static final String LEGACY_KEY_NAME = "device_name";
    private static final String KEY_KEEPALIVE = "setting_keepalive";
    private static final String KEY_ZOOM = "setting_zoom";

    private final Context context;
    private final SharedPreferences prefs;
    private boolean storageError;

    private static SharedPreferences appPrefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static boolean keepAliveEnabled(Context context) {
        return appPrefs(context).getBoolean(KEY_KEEPALIVE, true);
    }

    public static void setKeepAliveEnabled(Context context, boolean enabled) {
        appPrefs(context).edit().putBoolean(KEY_KEEPALIVE, enabled).apply();
    }

    public static float zoomFactor(Context context) {
        return Math.max(0.8f, Math.min(1.6f, appPrefs(context).getFloat(KEY_ZOOM, 1.0f)));
    }

    public static void setZoomFactor(Context context, float zoom) {
        appPrefs(context).edit().putFloat(KEY_ZOOM, Math.max(0.8f, Math.min(1.6f, zoom))).apply();
    }

    public PrefStore(Context context) {
        this.context = context.getApplicationContext();
        prefs = this.context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        storageError = prefs.getBoolean(KEY_STORAGE_ERROR, false);
        removeLegacyPlaintextCredentials();
        migrateLegacyIfNeeded();
        if (!storageError && prefs.contains(KEY_LAST_DEVICE)) {
            getLastDeviceId();
        }
        if (!storageError) {
            removeLegacyPairingKeys();
        }
    }

    public boolean hasStorageError() {
        return storageError;
    }

    private void markStorageError() {
        storageError = true;
        prefs.edit().putBoolean(KEY_STORAGE_ERROR, true).apply();
    }

    /** Удаляет только устаревшие credential-ключи; список устройств мигрируется отдельно. */
    private void removeLegacyPlaintextCredentials() {
        SharedPreferences.Editor editor = prefs.edit();
        boolean changed = false;
        for (String key : prefs.getAll().keySet()) {
            if (key.startsWith("auth_user_") || key.startsWith("auth_pass_")
                    || key.equals("setting_notifications")) {
                editor.remove(key);
                changed = true;
            } else if ((key.startsWith(PREFIX_CRED_STATUS) || key.startsWith(PREFIX_CRED_PROBED))
                    && !isHashedKey(key)) {
                // В старом имени ключа мог быть sid; статус безопасно сбросить.
                editor.remove(key);
                changed = true;
            }
        }
        if (changed) {
            editor.apply();
        }
        // Токен удалённой LAN-консоли больше не нужен.
        context.getSharedPreferences("zcode_control", Context.MODE_PRIVATE).edit().clear().apply();
    }

    private static boolean isHashedKey(String key) {
        int prefixLength = key.startsWith(PREFIX_CRED_STATUS)
                ? PREFIX_CRED_STATUS.length() : PREFIX_CRED_PROBED.length();
        String suffix = key.substring(prefixLength);
        return suffix.length() == 64 && suffix.matches("[0-9a-f]{64}");
    }

    private void migrateLegacyIfNeeded() {
        if (storageError) {
            return;
        }
        if (prefs.contains(KEY_DEVICES)) {
            getDevices();
            return;
        }
        String legacyUrl = prefs.getString(LEGACY_KEY_URL, null);
        if (legacyUrl == null || legacyUrl.trim().isEmpty()) {
            removeLegacyPairingKeys();
            return;
        }
        String normalized = PairUrl.parse(legacyUrl);
        String sid = PairUrl.extractDeviceSid(legacyUrl);
        if (normalized == null || sid == null) {
            // Непригодный legacy URL не должен бессрочно хранить возможный sid.
            removeLegacyPairingKeys();
            return;
        }
        String name = prefs.getString(LEGACY_KEY_NAME, "Компьютер");
        PairedDevice device = normalizeDevice(new PairedDevice(
                sid, normalized, name, System.currentTimeMillis()), sid);
        if (device == null) {
            removeLegacyPairingKeys();
            return;
        }
        List<PairedDevice> devices = new ArrayList<>();
        devices.add(device);
        if (saveDevices(devices)) {
            removeLegacyPairingKeys();
            setLastDeviceId(device.id);
        }
    }

    private void removeLegacyPairingKeys() {
        prefs.edit()
                .remove(LEGACY_KEY_URL)
                .remove(LEGACY_KEY_NAME)
                .remove("bound_at")
                .apply();
    }

    public List<PairedDevice> getDevices() {
        List<PairedDevice> result = new ArrayList<>();
        if (storageError) {
            return result;
        }
        String raw = prefs.getString(KEY_DEVICES, null);
        if (raw == null) {
            return result;
        }
        boolean legacyPlaintext = !SecureStore.isEncrypted(raw);
        boolean needsMigration = legacyPlaintext;
        try {
            String json = SecureStore.decrypt(raw);
            JSONArray array = new JSONArray(json);
            for (int i = 0; i < array.length(); i++) {
                JSONObject item = array.getJSONObject(i);
                String oldId = item.getString("id");
                String url = item.getString("url");
                String sid = PairUrl.extractDeviceSid(url);
                PairedDevice device = normalizeDevice(new PairedDevice(
                        oldId,
                        url,
                        item.getString("name"),
                        item.getLong("boundAt"),
                        item.has("mid") ? item.getString("mid") : null), sid);
                if (device == null) {
                    // Direct-режим удалён: старая запись не должна открыться с пустым URL.
                    if (PairUrl.isDirectDeviceId(oldId)) {
                        needsMigration = true;
                        continue;
                    }
                    throw new GeneralSecurityException("Неподдерживаемая запись привязки");
                }
                if (!device.id.equals(oldId) || !device.url.equals(url)) {
                    needsMigration = true;
                }
                result.add(device);
            }
        } catch (Exception e) {
            markStorageError();
            if (legacyPlaintext) {
                preserveLegacyCiphertext(raw);
            }
            return new ArrayList<>();
        }
        if (needsMigration && !saveDevices(result)) {
            return new ArrayList<>();
        }
        return result;
    }

    /**
     * Если старый JSON повреждён, не оставляем его открытым и не перезаписываем
     * новым списком. Сначала сохраняем ciphertext отдельно; исходный ключ удаляем
     * только после успешного commit. Ошибка остаётся видимой пользователю.
     */
    private void preserveLegacyCiphertext(String raw) {
        try {
            String encrypted = SecureStore.encrypt(raw);
            boolean saved = prefs.edit()
                    .putString(KEY_LEGACY_BACKUP, encrypted)
                    .remove(KEY_DEVICES)
                    .commit();
            if (!saved) {
                markStorageError();
            }
        } catch (GeneralSecurityException ignored) {
            // Не удаляем единственную копию, если Keystore недоступен.
            // storageError уже запрещает любые последующие изменения.
        }
    }

    public void addOrReplace(PairedDevice input) {
        if (storageError) {
            return;
        }
        String sid = PairUrl.extractDeviceSid(input.url);
        PairedDevice device = normalizeDevice(input, sid);
        if (device == null) {
            return;
        }
        List<PairedDevice> devices = getDevices();
        if (storageError) {
            return;
        }
        List<PairedDevice> next = new ArrayList<>();
        for (PairedDevice existing : devices) {
            String existingSid = PairUrl.extractDeviceSid(existing.url);
            boolean sameSid = sid != null && sid.equals(existingSid);
            boolean sameMachine = device.mid != null && device.mid.equals(existing.mid);
            if (!sameSid && !sameMachine) {
                next.add(existing);
            } else {
                clearCredentialState(existing.id);
            }
        }
        next.add(device);
        if (saveDevices(next)) {
            setLastDeviceId(device.id);
        }
    }

    public void remove(String id) {
        if (storageError || id == null) {
            return;
        }
        PairedDevice target = getDevice(id);
        if (target == null || storageError) {
            return;
        }
        List<PairedDevice> next = new ArrayList<>();
        for (PairedDevice device : getDevices()) {
            if (!device.id.equals(target.id)) {
                next.add(device);
            }
        }
        if (!saveDevices(next)) {
            return;
        }
        clearCredentialState(target.id);
        String last = getLastDeviceId();
        if (target.id.equals(last) || id.equals(last)) {
            prefs.edit().remove(KEY_LAST_DEVICE).apply();
        }
    }

    public PairedDevice getDevice(String id) {
        if (id == null || storageError) {
            return null;
        }
        for (PairedDevice device : getDevices()) {
            if (device.id.equals(id)) {
                return device;
            }
            String sid = PairUrl.extractDeviceSid(device.url);
            if (sid != null && sid.equals(id)) {
                return device;
            }
        }
        return null;
    }

    public PairedDevice getDeviceByMid(String mid) {
        if (mid == null || storageError) {
            return null;
        }
        for (PairedDevice device : getDevices()) {
            if (mid.equals(device.mid)) {
                return device;
            }
        }
        return null;
    }

    public String getLastDeviceId() {
        if (storageError) {
            return null;
        }
        String stored = prefs.getString(KEY_LAST_DEVICE, null);
        if (stored == null) {
            return null;
        }
        try {
            boolean encrypted = SecureStore.isEncrypted(stored);
            String value = SecureStore.decrypt(stored);
            PairedDevice device = getDevice(value);
            if (storageError) {
                return null;
            }
            if (device == null) {
                // Не передаём старый sid или неизвестный ID во внешний Intent.
                prefs.edit().remove(KEY_LAST_DEVICE).apply();
                return null;
            }
            if (!encrypted || !device.id.equals(value)) {
                setLastDeviceId(device.id);
            }
            return device.id;
        } catch (GeneralSecurityException e) {
            markStorageError();
            return null;
        }
    }

    public void setLastDeviceId(String id) {
        if (storageError) {
            return;
        }
        if (id == null) {
            prefs.edit().remove(KEY_LAST_DEVICE).apply();
            return;
        }
        try {
            boolean saved = prefs.edit()
                    .putString(KEY_LAST_DEVICE, SecureStore.encrypt(id))
                    .commit();
            if (!saved) {
                markStorageError();
            }
        } catch (GeneralSecurityException e) {
            markStorageError();
        }
    }

    public String getCredStatus(String id) {
        if (id == null || storageError) {
            return CredentialHealth.STATUS_UNKNOWN;
        }
        String value = prefs.getString(credentialKey(PREFIX_CRED_STATUS, id), null);
        return value == null ? CredentialHealth.STATUS_UNKNOWN : value;
    }

    public long getCredProbedAt(String id) {
        return id == null || storageError
                ? 0L : prefs.getLong(credentialKey(PREFIX_CRED_PROBED, id), 0L);
    }

    public void setCredStatus(String id, String status) {
        if (id == null || storageError) {
            return;
        }
        prefs.edit()
                .putString(credentialKey(PREFIX_CRED_STATUS, id), status)
                .putLong(credentialKey(PREFIX_CRED_PROBED, id), System.currentTimeMillis())
                .apply();
    }

    private boolean saveDevices(List<PairedDevice> devices) {
        if (storageError) {
            return false;
        }
        try {
            JSONArray array = new JSONArray();
            for (PairedDevice device : devices) {
                JSONObject item = new JSONObject();
                item.put("id", device.id);
                item.put("url", device.url);
                item.put("name", device.name == null ? "" : device.name);
                item.put("boundAt", device.boundAt);
                if (device.mid != null) {
                    item.put("mid", device.mid);
                }
                array.put(item);
            }
            String encrypted = SecureStore.encrypt(array.toString());
            boolean saved = prefs.edit()
                    .putString(KEY_DEVICES, encrypted)
                    .remove(KEY_LEGACY_BACKUP)
                    .remove(KEY_STORAGE_ERROR)
                    .commit();
            if (!saved) {
                markStorageError();
            }
            return saved;
        } catch (Exception e) {
            markStorageError();
            return false;
        }
    }

    private void clearCredentialState(String id) {
        if (id == null) {
            return;
        }
        prefs.edit()
                .remove(credentialKey(PREFIX_CRED_STATUS, id))
                .remove(credentialKey(PREFIX_CRED_PROBED, id))
                .apply();
    }

    private static PairedDevice normalizeDevice(PairedDevice input, String sid) {
        String normalizedUrl = PairUrl.parse(input.url);
        if (normalizedUrl == null || sid == null) {
            return null;
        }
        String localId = SecureStore.keyHash("zcode-device-v1:" + sid);
        String name = input.name == null || input.name.trim().isEmpty()
                ? "Компьютер" : input.name.trim();
        return new PairedDevice(localId, normalizedUrl, name, input.boundAt,
                PairUrl.extractDeviceMid(normalizedUrl));
    }

    private static String credentialKey(String prefix, String id) {
        return prefix + SecureStore.keyHash(id);
    }
}
