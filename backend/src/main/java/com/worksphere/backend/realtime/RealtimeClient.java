package com.worksphere.backend.realtime;

import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;

import java.time.Instant;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** One browser connection. Thread-safe: sends may come from any fan-out thread. */
final class RealtimeClient {

    static final CloseStatus UNAUTHORIZED = new CloseStatus(4401, "unauthorized");
    static final CloseStatus TOKEN_EXPIRED = new CloseStatus(4401, "token expired");

    private final WebSocketSession session;
    private final Set<Long> organizations = ConcurrentHashMap.newKeySet();
    private volatile Long userId;
    private volatile Instant tokenExpiresAt;
    private volatile long lastSeenMillis = System.currentTimeMillis();
    private final long connectedAtMillis = System.currentTimeMillis();

    RealtimeClient(WebSocketSession rawSession) {
        // Bounded send time and buffer: one slow browser cannot stall or exhaust the server.
        this.session = new ConcurrentWebSocketSessionDecorator(rawSession, 5_000, 64 * 1024);
    }

    String id() { return session.getId(); }
    Long userId() { return userId; }
    boolean authenticated() { return userId != null; }
    Instant tokenExpiresAt() { return tokenExpiresAt; }
    Set<Long> organizations() { return organizations; }
    long lastSeenMillis() { return lastSeenMillis; }
    long connectedAtMillis() { return connectedAtMillis; }
    void touch() { lastSeenMillis = System.currentTimeMillis(); }

    void authenticate(Long userId, Instant expiresAt) {
        this.tokenExpiresAt = expiresAt;
        this.userId = userId;
    }

    boolean subscribedTo(Long organizationId) { return organizations.contains(organizationId); }

    void send(String json) {
        try {
            if (session.isOpen()) {
                session.sendMessage(new TextMessage(json));
            }
        } catch (Exception ex) {
            close(CloseStatus.SESSION_NOT_RELIABLE);
        }
    }

    void close(CloseStatus status) {
        try {
            session.close(status);
        } catch (Exception ignored) {
            // already closed
        }
    }
}
