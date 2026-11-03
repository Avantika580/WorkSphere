package com.worksphere.backend.integration;

import org.junit.jupiter.api.Test;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** The most important tests in the system: one tenant must never see or touch another's data. */
class TenantIsolationIntegrationTest extends IntegrationTestBase {

    @Test
    void outsiderCannotSeeOrTouchAnotherOrganization() throws Exception {
        Account alice = register("alice");
        Account mallory = register("mallory");
        long aliceOrg = createOrg(alice, "Alice Corp");
        long projectId = createProject(alice, aliceOrg, "Secret project");
        long taskId = createTask(alice, aliceOrg, projectId, "Secret task", "");

        String base = "/api/orgs/" + aliceOrg;
        // Every route under a foreign org answers 404 (never 403: existence is not revealed).
        get(mallory, base).andExpect(status().isNotFound());
        get(mallory, base + "/members").andExpect(status().isNotFound());
        get(mallory, base + "/projects").andExpect(status().isNotFound());
        get(mallory, base + "/projects/" + projectId).andExpect(status().isNotFound());
        get(mallory, base + "/tasks").andExpect(status().isNotFound());
        get(mallory, base + "/tasks/" + taskId).andExpect(status().isNotFound());
        get(mallory, base + "/tasks/" + taskId + "/comments").andExpect(status().isNotFound());
        get(mallory, base + "/activity").andExpect(status().isNotFound());
        send(post(base + "/projects"), mallory, "{\"name\":\"Planted\"}").andExpect(status().isNotFound());
        send(delete(base + "/projects/" + projectId), mallory, null).andExpect(status().isNotFound());
        send(post(base + "/tasks/" + taskId + "/comments"), mallory, "{\"body\":\"hi\"}").andExpect(status().isNotFound());
    }

    @Test
    void idOfAnotherTenantsResourceIsInvisibleEvenThroughOwnOrganization() throws Exception {
        Account alice = register("alice2");
        Account bob = register("bob2");
        long aliceOrg = createOrg(alice, "Alice Corp 2");
        long bobOrg = createOrg(bob, "Bob Corp 2");
        long aliceProject = createProject(alice, aliceOrg, "Alice project");
        long aliceTask = createTask(alice, aliceOrg, aliceProject, "Alice task", "");

        // Bob is a legit member of bobOrg, but guesses Alice's ids inside HIS org path.
        get(bob, "/api/orgs/" + bobOrg + "/projects/" + aliceProject).andExpect(status().isNotFound());
        get(bob, "/api/orgs/" + bobOrg + "/tasks/" + aliceTask).andExpect(status().isNotFound());
        send(put("/api/orgs/" + bobOrg + "/tasks/" + aliceTask), bob,
                "{\"title\":\"hijack\",\"priority\":\"LOW\"}").andExpect(status().isNotFound());
        send(patch("/api/orgs/" + bobOrg + "/tasks/" + aliceTask + "/status"), bob,
                "{\"status\":\"DONE\"}").andExpect(status().isNotFound());
        send(delete("/api/orgs/" + bobOrg + "/tasks/" + aliceTask), bob, null).andExpect(status().isNotFound());
        // ...and cannot create a task in his org pointing at her project.
        send(post("/api/orgs/" + bobOrg + "/tasks"), bob,
                "{\"projectId\":" + aliceProject + ",\"title\":\"x\"}").andExpect(status().isNotFound());

        // Alice's data is untouched.
        get(alice, "/api/orgs/" + aliceOrg + "/tasks/" + aliceTask)
                .andExpect(status().isOk()).andExpect(jsonPath("$.title").value("Alice task"));
    }

    @Test
    void listsOnlyContainOwnTenantData() throws Exception {
        Account alice = register("alice3");
        Account bob = register("bob3");
        long aliceOrg = createOrg(alice, "Alice Corp 3");
        long bobOrg = createOrg(bob, "Bob Corp 3");
        createProject(alice, aliceOrg, "Alice only");
        createProject(bob, bobOrg, "Bob only");

        get(bob, "/api/orgs/" + bobOrg + "/projects")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].name").value("Bob only"));
        get(bob, "/api/orgs").andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void cannotAssignTaskToSomeoneOutsideTheOrganization() throws Exception {
        Account alice = register("alice4");
        Account outsider = register("outsider4");
        long org = createOrg(alice, "Alice Corp 4");
        long project = createProject(alice, org, "Proj");

        send(post("/api/orgs/" + org + "/tasks"), alice,
                "{\"projectId\":" + project + ",\"title\":\"t\",\"assigneeId\":" + outsider.id() + "}")
                .andExpect(status().isBadRequest());
    }

    @Test
    void removedMemberLosesAccessImmediately() throws Exception {
        Account owner = register("owner5");
        Account member = register("member5");
        long org = createOrg(owner, "Org 5");
        addMember(owner, org, member, "MEMBER");
        get(member, "/api/orgs/" + org + "/projects").andExpect(status().isOk());

        send(delete("/api/orgs/" + org + "/members/" + member.id()), owner, null).andExpect(status().isNoContent());

        // Same (still valid) JWT, but authorization is re-checked against memberships on every request.
        get(member, "/api/orgs/" + org + "/projects").andExpect(status().isNotFound());
    }
}
