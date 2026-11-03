package com.worksphere.backend.realtime;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Predicate;

/**
 * Fans committed changes out to connected browsers.
 *
 * Messages are invalidation signals (ids only). Clients refetch through the normal REST API, so every
 * byte of tenant data still passes through TenantAccessService: the socket cannot leak data that REST would not.
 *
 * Listeners run AFTER_COMMIT, so a rolled-back change is never announced and a client that refetches
 * immediately is guaranteed to see the committed state. State is per-JVM: with several backend instances
 * a change is only pushed to sockets on the instance that handled it (see docs/ARCHITECTURE.md, section 7).
 */
@Service
public class RealtimeService {

    static final int MAX_CONNECTIONS_PER_USER = 10;
    static final int MAX_SUBSCRIPTIONS_PER_CLIENT = 20;
    static final long AUTH_TIMEOUT_MILLIS = 5_000;
    static final long IDLE_TIMEOUT_MILLIS = 90_000;

    private static final Logger log = LoggerFactory.getLogger(RealtimeService.class);

    private final Map<String, RealtimeClient> clients = new ConcurrentHashMap<>();
    // Virtual threads: a slow socket blocks its own task, never the request thread that committed.
    private final ExecutorService fanout = Executors.newVirtualThreadPerTaskExecutor();

    // ---------- connection registry (used by the WebSocket handler) ----------

    void register(RealtimeClient client) { clients.put(client.id(), client); }

    void unregister(String sessionId) { clients.remove(sessionId); }

    RealtimeClient find(String sessionId) { return clients.get(sessionId); }

    long connectionsOf(Long userId) {
        return clients.values().stream().filter(c -> userId.equals(c.userId())).count();
    }

    int connectionCount() { return clients.size(); }

    // ---------- application events -> sockets ----------

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void onOrgChanged(OrgChangedEvent e) {
        String json = "{\"type\":\"org.changed\",\"orgId\":" + e.organizationId()
                + ",\"entity\":" + Json.str(e.entityType())
                + ",\"entityId\":" + e.entityId()
                + ",\"action\":" + Json.str(e.action())
                + ",\"actorId\":" + e.actorId() + "}";
        dispatch(c -> c.authenticated() && c.subscribedTo(e.organizationId()), json);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void onUserNotified(UserNotifiedEvent e) {
        dispatch(c -> e.userId().equals(c.userId()), "{\"type\":\"notification\"}");
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void onMembershipRevoked(MembershipRevokedEvent e) {
        fanout.execute(() -> clients.values().stream()
                .filter(c -> e.userId().equals(c.userId()) && c.organizations().remove(e.organizationId()))
                .forEach(c -> c.send("{\"type\":\"unsubscribed\",\"orgId\":" + e.organizationId() + "}")));
    }

    private void dispatch(Predicate<RealtimeClient> target, String json) {
        if (clients.isEmpty()) {
            return;
        }
        fanout.execute(() -> clients.values().stream().filter(target).forEach(c -> c.send(json)));
    }

    // ---------- housekeeping ----------

    /** Closes sockets that never authenticated, went silent, or hold an expired token. */
    @Scheduled(fixedDelay = 5_000)
    void sweep() {
        long now = System.currentTimeMillis();
        Instant instant = Instant.now();
        for (RealtimeClient c : clients.values()) {
            if (!c.authenticated()) {
                if (now - c.connectedAtMillis() > AUTH_TIMEOUT_MILLIS) {
                    log.debug("Closing unauthenticated socket {}", c.id());
                    c.close(RealtimeClient.UNAUTHORIZED);
                }
            } else if (c.tokenExpiresAt() != null && instant.isAfter(c.tokenExpiresAt())) {
                c.close(RealtimeClient.TOKEN_EXPIRED);
            } else if (now - c.lastSeenMillis() > IDLE_TIMEOUT_MILLIS) {
                c.close(org.springframework.web.socket.CloseStatus.GOING_AWAY);
            }
        }
    }

    @PreDestroy
    void shutdown() {
        fanout.shutdown();
        clients.values().forEach(c -> c.close(org.springframework.web.socket.CloseStatus.SERVICE_RESTARTED));
    }
}
