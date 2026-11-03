package com.worksphere.backend.integration;

import com.jayway.jsonpath.JsonPath;
import com.worksphere.backend.event.EventProcessingService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.beans.factory.annotation.Value;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.util.UUID;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Real sockets against a real server port. Business changes are made over real HTTP to the same server, so this
 * exercises the full path: request, commit, AFTER_COMMIT listener, fan-out, socket.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "worksphere.events.scheduling-enabled=false",
        "worksphere.cors.allowed-origins=http://localhost:5173"
})
class RealtimeIntegrationTest extends IntegrationTestBase {

    @Value("${local.server.port}") int port;
    @Autowired EventProcessingService outbox;


    // ---------- setup over REAL HTTP (not MockMvc), so the whole stack is the one the sockets talk to ----------

    private final HttpClient http = HttpClient.newHttpClient();

    private record Reply(int status, String body) {
    }

    private Reply call(String method, String path, String token, String json) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json");
        if (token != null) {
            b.header("Authorization", "Bearer " + token);
        }
        b.method(method, json == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(json));
        HttpResponse<String> r = http.send(b.build(), HttpResponse.BodyHandlers.ofString());
        return new Reply(r.statusCode(), r.body());
    }

    /** Fails with the status and body, so a broken setup call explains itself. */
    private String ok(String what, Reply r) {
        assertTrue(r.status() / 100 == 2, what + " failed: HTTP " + r.status() + " " + r.body());
        return r.body();
    }

    @Override
    protected Account register(String label) throws Exception {
        String email = label + "-" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        String body = ok("register", call("POST", "/api/auth/register", null,
                "{\"email\":\"" + email + "\",\"password\":\"password123\",\"fullName\":\"" + label + "\"}"));
        return new Account(email, JsonPath.read(body, "$.token"), id(body, "$.user.id"));
    }

    @Override
    protected long createOrg(Account owner, String name) throws Exception {
        return id(ok("createOrg", call("POST", "/api/orgs", owner.token(), "{\"name\":\"" + name + "\"}")), "$.id");
    }

    @Override
    protected long createProject(Account who, long orgId, String name) throws Exception {
        return id(ok("createProject", call("POST", "/api/orgs/" + orgId + "/projects", who.token(),
                "{\"name\":\"" + name + "\"}")), "$.id");
    }

    @Override
    protected long createTask(Account who, long orgId, long projectId, String title, String extraJson) throws Exception {
        return id(ok("createTask", call("POST", "/api/orgs/" + orgId + "/tasks", who.token(),
                "{\"projectId\":" + projectId + ",\"title\":\"" + title + "\"" + extraJson + "}")), "$.id");
    }

    @Override
    protected void addMember(Account actor, long orgId, Account target, String role) throws Exception {
        ok("addMember", call("POST", "/api/orgs/" + orgId + "/members", actor.token(),
                "{\"email\":\"" + target.email() + "\",\"role\":\"" + role + "\"}"));
    }

    private void removeMember(Account actor, long orgId, Account target) throws Exception {
        ok("removeMember", call("DELETE", "/api/orgs/" + orgId + "/members/" + target.id(), actor.token(), null));
    }

    /** Collects every text frame the server sends. */
    private static final class Probe implements WebSocket.Listener {
        final LinkedBlockingQueue<String> messages = new LinkedBlockingQueue<>();
        volatile Integer closeCode;
        private final StringBuilder partial = new StringBuilder();
        WebSocket socket;

        @Override
        public CompletionStage<?> onText(WebSocket ws, CharSequence data, boolean last) {
            partial.append(data);
            if (last) {
                messages.add(partial.toString());
                partial.setLength(0);
            }
            ws.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onClose(WebSocket ws, int code, String reason) {
            closeCode = code;
            return null;
        }

        String next() throws InterruptedException {
            return messages.poll(5, TimeUnit.SECONDS);
        }

        /** Next message of the given type, skipping others; null if none arrives in time. */
        String next(String type) throws InterruptedException {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (System.nanoTime() < deadline) {
                String m = messages.poll(200, TimeUnit.MILLISECONDS);
                if (m != null && type.equals(JsonPath.read(m, "$.type"))) {
                    return m;
                }
            }
            return null;
        }

        boolean quiet() throws InterruptedException {
            return messages.poll(700, TimeUnit.MILLISECONDS) == null;
        }

        void send(String text) {
            socket.sendText(text, true).join();
        }
    }

    private Probe connect() {
        Probe probe = new Probe();
        probe.socket = HttpClient.newHttpClient().newWebSocketBuilder()
                .header("Origin", "http://localhost:5173")
                .buildAsync(URI.create("ws://localhost:" + port + "/api/ws"), probe).join();
        return probe;
    }

    private Probe connectAs(Account who) throws Exception {
        Probe p = connect();
        p.send("AUTH " + who.token());
        assertEquals("ready", JsonPath.read(p.next(), "$.type"));
        return p;
    }

    private void subscribe(Probe p, long orgId) throws Exception {
        p.send("SUB " + orgId);
        assertEquals("subscribed", JsonPath.read(p.next(), "$.type"));
    }

    @Test
    void memberReceivesChangeAfterCommit() throws Exception {
        Account alice = register("rt-alice");
        long org = createOrg(alice, "Realtime Org");
        long project = createProject(alice, org, "Board project");
        Probe ws = connectAs(alice);
        subscribe(ws, org);

        long task = createTask(alice, org, project, "Live task", "");

        String msg = ws.next("org.changed");
        assertNotNull(msg, "expected an org.changed message");
        assertEquals((int) org, (int) JsonPath.read(msg, "$.orgId"));
        assertEquals("TASK", JsonPath.read(msg, "$.entity"));
        assertEquals("TASK_CREATED", JsonPath.read(msg, "$.action"));
        assertEquals(task, ((Number) JsonPath.read(msg, "$.entityId")).longValue());
    }

    @Test
    void outsiderCannotSubscribeAndReceivesNothing() throws Exception {
        Account alice = register("rt-owner");
        Account mallory = register("rt-mallory");
        long org = createOrg(alice, "Private Org");
        long project = createProject(alice, org, "Board project");
        Probe ws = connectAs(mallory);

        ws.send("SUB " + org);
        String reply = ws.next();
        assertEquals("error", JsonPath.read(reply, "$.type"));
        assertEquals("not_found", JsonPath.read(reply, "$.code"));

        createTask(alice, org, project, "Secret", "");
        assertTrue(ws.quiet(), "a non-member must never receive another tenant's events");
    }

    @Test
    void connectionWithBadTokenIsClosed() throws Exception {
        Probe ws = connect();
        ws.send("AUTH not-a-jwt");
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (ws.closeCode == null && System.nanoTime() < deadline) {
            Thread.sleep(50);
        }
        assertEquals(4401, ws.closeCode);
    }

    @Test
    void commandsBeforeAuthCloseTheSocket() throws Exception {
        Probe ws = connect();
        ws.send("SUB 1");
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (ws.closeCode == null && System.nanoTime() < deadline) {
            Thread.sleep(50);
        }
        assertEquals(4401, ws.closeCode);
    }

    @Test
    void removedMemberIsUnsubscribedAndStopsReceiving() throws Exception {
        Account alice = register("rt-boss");
        Account bob = register("rt-bob");
        long org = createOrg(alice, "Shrinking Org");
        long project = createProject(alice, org, "Board project");
        addMember(alice, org, bob, "MEMBER");
        Probe bobWs = connectAs(bob);
        subscribe(bobWs, org);

        removeMember(alice, org, bob);

        assertNotNull(bobWs.next("unsubscribed"), "removed member should be told the subscription ended");
        createTask(alice, org, project, "After removal", "");
        assertNull(bobWs.next("org.changed"), "removed member must not receive further events");
    }

    @Test
    void assigneeIsPushedANotificationSignalOnceOutboxRuns() throws Exception {
        Account alice = register("rt-assigner");
        Account bob = register("rt-assignee");
        long org = createOrg(alice, "Notify Org");
        long project = createProject(alice, org, "Board project");
        addMember(alice, org, bob, "MEMBER");
        Probe bobWs = connectAs(bob); // no org subscription needed: notifications are per user

        createTask(alice, org, project, "For bob", ",\"assigneeId\":" + bob.id());
        outbox.processBatch();

        assertNotNull(bobWs.next("notification"));
    }
}