package com.worksphere.backend.integration;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import java.util.UUID;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

/**
 * Full-stack tests: real Spring context, real security filter chain, real Flyway migrations
 * against a throw-away PostgreSQL container. Skipped automatically when Docker is unavailable.
 *
 * One container is shared by all test classes (started lazily on first use).
 */
@SpringBootTest(properties = {
        // The poller is disabled so tests drive outbox processing deterministically.
        "worksphere.events.scheduling-enabled=false"
})
@EnabledIf("com.worksphere.backend.integration.IntegrationTestBase#dockerAvailable")
public abstract class IntegrationTestBase {

    private static PostgreSQLContainer postgres;

    static boolean dockerAvailable() {
        try {
            return DockerClientFactory.instance().isDockerAvailable();
        } catch (Throwable t) {
            return false;
        }
    }

    private static synchronized PostgreSQLContainer postgres() {
        if (postgres == null) {
            postgres = new PostgreSQLContainer("postgres:17");
            postgres.start();
        }
        return postgres;
    }

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> postgres().getJdbcUrl());
        registry.add("spring.datasource.username", () -> postgres().getUsername());
        registry.add("spring.datasource.password", () -> postgres().getPassword());
    }

    @Autowired
    protected WebApplicationContext context;

    protected MockMvc mvc;

    @BeforeEach
    void buildMockMvc() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    // ---------- tiny API client helpers ----------

    protected record Account(String email, String token, long id) {
    }

    protected Account register(String label) throws Exception {
        String email = label + "-" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        String body = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"password123\",\"fullName\":\"" + label + "\"}"))
                .andReturn().getResponse().getContentAsString();
        return new Account(email, JsonPath.read(body, "$.token"), id(body, "$.user.id"));
    }

    protected long createOrg(Account owner, String name) throws Exception {
        String body = send(post("/api/orgs"), owner, "{\"name\":\"" + name + "\"}")
                .andReturn().getResponse().getContentAsString();
        return id(body, "$.id");
    }

    protected long createProject(Account who, long orgId, String name) throws Exception {
        String body = send(post("/api/orgs/" + orgId + "/projects"), who, "{\"name\":\"" + name + "\"}")
                .andReturn().getResponse().getContentAsString();
        return id(body, "$.id");
    }

    protected long createTask(Account who, long orgId, long projectId, String title, String extraJson) throws Exception {
        String body = send(post("/api/orgs/" + orgId + "/tasks"), who,
                "{\"projectId\":" + projectId + ",\"title\":\"" + title + "\"" + extraJson + "}")
                .andReturn().getResponse().getContentAsString();
        return id(body, "$.id");
    }

    protected void addMember(Account actor, long orgId, Account target, String role) throws Exception {
        send(post("/api/orgs/" + orgId + "/members"), actor,
                "{\"email\":\"" + target.email() + "\",\"role\":\"" + role + "\"}");
    }

    protected ResultActions send(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder builder,
                                 Account who, String json) throws Exception {
        builder.header("Authorization", "Bearer " + who.token());
        if (json != null) {
            builder.contentType(MediaType.APPLICATION_JSON).content(json);
        }
        return mvc.perform(builder);
    }

    protected ResultActions get(Account who, String url) throws Exception {
     return send(MockMvcRequestBuilders.get(url), who, null);
    }

    protected static long id(String json, String path) {
        return ((Number) JsonPath.read(json, path)).longValue();
    }
}
