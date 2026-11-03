package com.worksphere.backend.realtime;

import com.worksphere.backend.organization.MembershipRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

/**
 * Line protocol, client to server (one command per text frame):
 * <pre>
 *   AUTH &lt;jwt&gt;       must be the first frame; the token is never placed in the URL
 *   SUB &lt;orgId&gt;      start receiving changes of an organization (members only)
 *   UNSUB &lt;orgId&gt;
 *   PING
 * </pre>
 * Server to client: JSON objects with a "type" of ready, subscribed, unsubscribed, error, pong,
 * org.changed or notification. See docs/API.md.
 */
@Component
public class RealtimeWebSocketHandler extends TextWebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(RealtimeWebSocketHandler.class);

    private final RealtimeService realtime;
    private final JwtDecoder jwtDecoder;
    private final MembershipRepository memberships;

    public RealtimeWebSocketHandler(RealtimeService realtime, JwtDecoder jwtDecoder, MembershipRepository memberships) {
        this.realtime = realtime;
        this.jwtDecoder = jwtDecoder;
        this.memberships = memberships;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        realtime.register(new RealtimeClient(session));
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        realtime.unregister(session.getId());
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        log.debug("WebSocket transport error on {}: {}", session.getId(), exception.getMessage());
        realtime.unregister(session.getId());
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        RealtimeClient client = realtime.find(session.getId());
        if (client == null) {
            return;
        }
        client.touch();
        String payload = message.getPayload().trim();
        int space = payload.indexOf(' ');
        String command = (space < 0 ? payload : payload.substring(0, space)).toUpperCase();
        String argument = space < 0 ? "" : payload.substring(space + 1).trim();

        if (!client.authenticated()) {
            if (command.equals("AUTH")) {
                authenticate(client, argument);
            } else {
                client.close(RealtimeClient.UNAUTHORIZED);
            }
            return;
        }
        switch (command) {
            case "SUB" -> subscribe(client, argument);
            case "UNSUB" -> unsubscribe(client, argument);
            case "PING" -> client.send("{\"type\":\"pong\"}");
            case "AUTH" -> { /* already authenticated: ignore */ }
            default -> client.send("{\"type\":\"error\",\"code\":\"unknown_command\"}");
        }
    }

    private void authenticate(RealtimeClient client, String token) {
        try {
            Jwt jwt = jwtDecoder.decode(token); // verifies signature and expiry
            Long userId = Long.valueOf(jwt.getSubject());
            if (realtime.connectionsOf(userId) >= RealtimeService.MAX_CONNECTIONS_PER_USER) {
                client.send("{\"type\":\"error\",\"code\":\"too_many_connections\"}");
                client.close(CloseStatus.POLICY_VIOLATION);
                return;
            }
            client.authenticate(userId, jwt.getExpiresAt());
            client.send("{\"type\":\"ready\"}");
        } catch (JwtException | IllegalArgumentException ex) {
            client.close(RealtimeClient.UNAUTHORIZED);
        }
    }

    private void subscribe(RealtimeClient client, String argument) {
        Long orgId = parseId(argument);
        if (orgId == null) {
            client.send("{\"type\":\"error\",\"code\":\"bad_request\"}");
            return;
        }
        // Same answer for "no such org" and "not your org": existence is never revealed (like the REST API's 404).
        boolean allowed = memberships.existsByOrganizationIdAndUserId(orgId, client.userId())
                && (client.organizations().size() < RealtimeService.MAX_SUBSCRIPTIONS_PER_CLIENT
                || client.subscribedTo(orgId));
        if (!allowed) {
            client.send("{\"type\":\"error\",\"code\":\"not_found\",\"orgId\":" + orgId + "}");
            return;
        }
        client.organizations().add(orgId);
        client.send("{\"type\":\"subscribed\",\"orgId\":" + orgId + "}");
    }

    private void unsubscribe(RealtimeClient client, String argument) {
        Long orgId = parseId(argument);
        if (orgId != null && client.organizations().remove(orgId)) {
            client.send("{\"type\":\"unsubscribed\",\"orgId\":" + orgId + "}");
        }
    }

    private static Long parseId(String s) {
        try {
            long v = Long.parseLong(s);
            return v > 0 ? v : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
