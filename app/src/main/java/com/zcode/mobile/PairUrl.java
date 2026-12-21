package com.zcode.mobile;

import java.io.UnsupportedEncodingException;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Проверка и каноническая сериализация официальных pairing URL. */
public final class PairUrl {

    private static final String[] ALLOWED_HOSTS = {"zcode.z.ai", "zcode.chatglm.site", "www.zcode.z.ai"};
    private static final List<String> V4_QUERY_KEYS = Arrays.asList(
            "sid", "mid", "name", "app_version");
    private static final List<String> V3_QUERY_KEYS = Arrays.asList(
            "sid", "mid", "name", "app_version", "hash", "t");

    /** Только для распознавания и удаления записей старого direct-режима. */
    public static final String DIRECT_PREFIX = "direct:";

    private PairUrl() {
    }

    public static boolean isAllowedHost(String host) {
        if (host == null) {
            return false;
        }
        String normalized = host.trim().toLowerCase(Locale.ROOT);
        for (String allowed : ALLOWED_HOSTS) {
            if (normalized.equals(allowed)) {
                return true;
            }
        }
        return false;
    }

    public static boolean isDirectDeviceId(String id) {
        return id != null && id.startsWith(DIRECT_PREFIX);
    }

    /**
     * Принимает только официальный HTTPS URL на порту 443. Неизвестные query
     * параметры отбрасываются, userinfo/fragment и дубли известных ключей — запрещены.
     */
    public static String parse(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        final URI uri;
        try {
            uri = URI.create(trimmed);
        } catch (IllegalArgumentException e) {
            return null;
        }
        String host = uri.getHost();
        int port = uri.getPort();
        if (!"https".equalsIgnoreCase(uri.getScheme()) || !isAllowedHost(host)
                || (port != -1 && port != 443) || uri.getUserInfo() != null
                || uri.getRawFragment() != null) {
            return null;
        }
        String path = uri.getRawPath();
        boolean isV4 = "/remote/v4".equals(path) || "/remote/v4/".equals(path);
        boolean isV3 = "/remote/v3".equals(path) || "/remote/v3/".equals(path);
        if (!isV4 && !isV3) {
            return null;
        }

        final Map<String, List<String>> query;
        try {
            query = parseQuery(uri.getRawQuery());
        } catch (IllegalArgumentException e) {
            return null;
        }
        List<String> allowedKeys = isV4 ? V4_QUERY_KEYS : V3_QUERY_KEYS;
        if (hasDuplicates(query, allowedKeys)) {
            return null;
        }
        String sid = singleValue(query, "sid");
        if (sid == null || sid.trim().isEmpty()) {
            return null;
        }
        if (isV3) {
            String hash = singleValue(query, "hash");
            if (hash == null || hash.trim().isEmpty()) {
                return null;
            }
        }

        String normalizedPath = path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
        StringBuilder normalized = new StringBuilder("https://")
                .append(host.toLowerCase(Locale.ROOT))
                .append(normalizedPath);
        char separator = '?';
        for (String key : allowedKeys) {
            String value = singleValue(query, key);
            if (value != null) {
                normalized.append(separator)
                        .append(encode(key))
                        .append('=')
                        .append(encode(value));
                separator = '&';
            }
        }
        return normalized.toString();
    }

    public static String extractDeviceName(String raw) {
        String name = extractQueryValue(raw, "name");
        return name == null || name.trim().isEmpty() ? "Компьютер" : name.trim();
    }

    public static String extractDeviceSid(String raw) {
        String sid = extractQueryValue(raw, "sid");
        return sid == null || sid.trim().isEmpty() ? null : sid.trim();
    }

    public static String extractDeviceMid(String raw) {
        String mid = extractQueryValue(raw, "mid");
        return mid == null || mid.trim().isEmpty() ? null : mid.trim();
    }

    private static String extractQueryValue(String raw, String key) {
        if (raw == null) {
            return null;
        }
        try {
            URI uri = URI.create(raw.trim());
            return singleValue(parseQuery(uri.getRawQuery()), key);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static boolean hasDuplicates(Map<String, List<String>> query, List<String> keys) {
        for (String key : keys) {
            List<String> values = query.get(key);
            if (values != null && values.size() > 1) {
                return true;
            }
        }
        return false;
    }

    private static String singleValue(Map<String, List<String>> query, String key) {
        List<String> values = query.get(key);
        return values == null || values.size() != 1 ? null : values.get(0);
    }

    private static Map<String, List<String>> parseQuery(String rawQuery) {
        Map<String, List<String>> result = new LinkedHashMap<>();
        if (rawQuery == null || rawQuery.isEmpty()) {
            return result;
        }
        for (String pair : rawQuery.split("&", -1)) {
            if (pair.isEmpty()) {
                continue;
            }
            int equals = pair.indexOf('=');
            String rawKey = equals >= 0 ? pair.substring(0, equals) : pair;
            String rawValue = equals >= 0 ? pair.substring(equals + 1) : "";
            if (rawKey.isEmpty()) {
                throw new IllegalArgumentException("Пустой ключ query");
            }
            String key = decode(rawKey);
            String value = decode(rawValue);
            result.computeIfAbsent(key, ignored -> new ArrayList<>()).add(value);
        }
        return result;
    }

    private static String decode(String value) {
        try {
            return URLDecoder.decode(value, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException("UTF-8 недоступен", e);
        }
    }

    private static String encode(String value) {
        try {
            return URLEncoder.encode(value, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException("UTF-8 недоступен", e);
        }
    }
}
