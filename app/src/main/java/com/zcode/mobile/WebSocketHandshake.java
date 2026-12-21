package com.zcode.mobile;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;

/** Проверка server handshake RFC 6455 без Android-зависимостей для unit-тестов. */
final class WebSocketHandshake {

    private static final String WEBSOCKET_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11";

    private WebSocketHandshake() {
    }

    static boolean isValidUpgrade(String response, String webSocketKey) {
        if (response == null || webSocketKey == null) {
            return false;
        }
        String[] lines = response.split("\\r\\n");
        if (lines.length == 0 || !lines[0].matches("HTTP/1\\.1 101(?: .*)?")) {
            return false;
        }
        String actualAccept = null;
        boolean upgrade = false;
        boolean connection = false;
        for (int i = 1; i < lines.length; i++) {
            int colon = lines[i].indexOf(':');
            if (colon <= 0) {
                continue;
            }
            String name = lines[i].substring(0, colon).trim();
            String value = lines[i].substring(colon + 1).trim();
            if ("Sec-WebSocket-Accept".equalsIgnoreCase(name)) {
                if (actualAccept != null) {
                    return false;
                }
                actualAccept = value;
            } else if ("Upgrade".equalsIgnoreCase(name)) {
                upgrade = "websocket".equalsIgnoreCase(value);
            } else if ("Connection".equalsIgnoreCase(name)) {
                for (String part : value.split(",")) {
                    if ("upgrade".equalsIgnoreCase(part.trim())) {
                        connection = true;
                    }
                }
            }
        }
        if (!upgrade || !connection || actualAccept == null) {
            return false;
        }
        try {
            String expected = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1")
                    .digest((webSocketKey + WEBSOCKET_GUID).getBytes(StandardCharsets.US_ASCII)));
            return MessageDigest.isEqual(expected.getBytes(StandardCharsets.US_ASCII),
                    actualAccept.getBytes(StandardCharsets.US_ASCII));
        } catch (Exception e) {
            return false;
        }
    }
}
