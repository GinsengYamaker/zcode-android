package com.zcode.mobile;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class WebSocketHandshakeTest {

    private static final String KEY = "dGhlIHNhbXBsZSBub25jZQ==";
    private static final String ACCEPT = "s3pPLMBiTxaQ9kYGzzhZRbK+xOo=";

    @Test
    public void rfcExampleIsAccepted() {
        String response = "HTTP/1.1 101 Switching Protocols\r\n"
                + "Upgrade: websocket\r\n"
                + "Connection: Upgrade\r\n"
                + "Sec-WebSocket-Accept: " + ACCEPT + "\r\n\r\n";
        assertTrue(WebSocketHandshake.isValidUpgrade(response, KEY));
    }

    @Test
    public void computedAcceptIsAccepted() throws Exception {
        String accept = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1")
                .digest((KEY + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11")
                        .getBytes(StandardCharsets.US_ASCII)));
        String response = "HTTP/1.1 101\r\nUpgrade: WebSocket\r\nConnection: keep-alive, Upgrade\r\n"
                + "Sec-WebSocket-Accept: " + accept + "\r\n\r\n";
        assertTrue(WebSocketHandshake.isValidUpgrade(response, KEY));
    }

    @Test
    public void rejectsWrongAcceptMissingHeadersAndWrongStatus() {
        assertFalse(WebSocketHandshake.isValidUpgrade(
                "HTTP/1.1 101\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n"
                        + "Sec-WebSocket-Accept: wrong\r\n\r\n", KEY));
        assertFalse(WebSocketHandshake.isValidUpgrade(
                "HTTP/1.1 101\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: " + ACCEPT + "\r\n\r\n", KEY));
        assertFalse(WebSocketHandshake.isValidUpgrade(
                "HTTP/1.1 200 OK\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n"
                        + "Sec-WebSocket-Accept: " + ACCEPT + "\r\n\r\n", KEY));
        assertFalse(WebSocketHandshake.isValidUpgrade(null, KEY));
    }

    @Test
    public void rejectsDuplicateAccept() {
        String response = "HTTP/1.1 101\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n"
                + "Sec-WebSocket-Accept: " + ACCEPT + "\r\n"
                + "Sec-WebSocket-Accept: " + ACCEPT + "\r\n\r\n";
        assertFalse(WebSocketHandshake.isValidUpgrade(response, KEY));
    }
}
