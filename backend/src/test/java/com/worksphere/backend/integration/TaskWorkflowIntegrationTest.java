package com.worksphere.backend.integration;

import com.worksphere.backend.event.EventProcessingService;
import com.worksphere.backend.event.EventStatus;
import com.worksphere.backend.event.DomainEventRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

class TaskWorkflowIntegrationTest extends IntegrationTestBase {

    @Autowired private EventProcessingService eventProcessing;
    @Autowired private DomainEventRepository events;

    @Test
    void searchFiltersSortAndPagination() throws Exception {
        Account owner = register("search");
        Account dev = register("dev");
        long org = createOrg(owner, "Search Org");
        addMember(owner, org, dev, "MEMBER");
        long p1 = createProject(owner, org, "Alpha");
        long p2 = createProject(owner, org, "Beta");
        createTask(owner, org, p1, "Fix login bug", ",\"priority\":\"URGENT\",\"dueDate\":\"2030-01-10\"");
        createTask(owner, org, p1, "Write docs", ",\"priority\":\"LOW\",\"dueDate\":\"2030-06-01\",\"assigneeId\":" + dev.id());
        long done = createTask(owner, org, p2, "Ship release 100%", ",\"priority\":\"HIGH\"");
        send(patch("/api/orgs/" + org + "/tasks/" + done + "/status"), owner, "{\"status\":\"DONE\"}").andExpect(status().isOk());

        String t = "/api/orgs/" + org + "/tasks";
        get(owner, t).andExpect(jsonPath("$.totalElements").value(3));
        get(owner, t + "?projectId=" + p1).andExpect(jsonPath("$.totalElements").value(2));
        get(owner, t + "?status=DONE").andExpect(jsonPath("$.totalElements").value(1));
        get(owner, t + "?priority=URGENT").andExpect(jsonPath("$.content[0].title").value("Fix login bug"));
        get(owner, t + "?assigneeId=" + dev.id()).andExpect(jsonPath("$.totalElements").value(1));
        get(owner, t + "?q=LOGIN").andExpect(jsonPath("$.totalElements").value(1));          // case-insensitive
        // "%" is a literal character, not a SQL wildcard: "100%" matches one title, "%" alone matches only that one too.
       send(MockMvcRequestBuilders.get(t).param("q", "100%"), owner, null).andExpect(jsonPath("$.totalElements").value(1));
       send(MockMvcRequestBuilders.get(t).param("q", "%"), owner, null).andExpect(jsonPath("$.totalElements").value(1));
        get(owner, t + "?dueBefore=2030-03-01").andExpect(jsonPath("$.totalElements").value(1));
        get(owner, t + "?sortBy=title&direction=asc&size=2")
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[0].title").value("Fix login bug"))
                .andExpect(jsonPath("$.totalPages").value(2));
        get(owner, t + "?sortBy=version").andExpect(status().isBadRequest());
    }

    @Test
    void statusCommentsAndHistory() throws Exception {
        Account owner = register("history");
        long org = createOrg(owner, "History Org");
        long project = createProject(owner, org, "Proj");
        long task = createTask(owner, org, project, "Track me", "");
        String base = "/api/orgs/" + org + "/tasks/" + task;

        send(patch(base + "/status"), owner, "{\"status\":\"IN_PROGRESS\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("IN_PROGRESS"));
        send(post(base + "/comments"), owner, "{\"body\":\"Started\"}").andExpect(status().isCreated());
        send(put(base), owner, "{\"title\":\"Track me v2\",\"priority\":\"HIGH\"}").andExpect(status().isOk());

        get(owner, base + "/comments").andExpect(jsonPath("$.content[0].body").value("Started"));
        get(owner, base + "/activity")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(4)); // created, status, comment, updated
    }

    @Test
    void assignmentFlowsThroughOutboxIntoNotifications() throws Exception {
        Account owner = register("assigner");
        Account dev = register("assignee");
        long org = createOrg(owner, "Notify Org");
        addMember(owner, org, dev, "MEMBER");
        long project = createProject(owner, org, "Proj");
        long task = createTask(owner, org, project, "Review PR", ",\"assigneeId\":" + dev.id());
        send(post("/api/orgs/" + org + "/tasks/" + task + "/comments"), owner, "{\"body\":\"ping\"}");

        // Before the background job runs there is nothing visible yet (asynchronous by design).
        get(dev, "/api/notifications/unread-count").andExpect(jsonPath("$.count").value(0));

        // Drain until empty: other tests in the shared DB may have left events behind.
        while (eventProcessing.processBatch() > 0) {
            // keep going
        }

        // member-added + task-assigned + comment-added
        get(dev, "/api/notifications/unread-count").andExpect(jsonPath("$.count").value(3));
        get(dev, "/api/notifications").andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(3));
        // The actor never gets notified about their own actions.
        get(owner, "/api/notifications/unread-count").andExpect(jsonPath("$.count").value(0));

        send(post("/api/notifications/read-all"), dev, null).andExpect(status().isNoContent());
        get(dev, "/api/notifications/unread-count").andExpect(jsonPath("$.count").value(0));
        assertEquals(0, events.countByStatus(EventStatus.PENDING));
    }

    @Test
    void usersOnlySeeAndModifyTheirOwnNotifications() throws Exception {
        Account owner = register("n-owner");
        Account dev = register("n-dev");
        Account snoop = register("n-snoop");
        long org = createOrg(owner, "Notify Org 2");
        addMember(owner, org, dev, "MEMBER");
        while (eventProcessing.processBatch() > 0) {
            // drain
        }
        String body = get(dev, "/api/notifications").andReturn().getResponse().getContentAsString();
        long notificationId = id(body, "$.content[0].id");

        send(post("/api/notifications/" + notificationId + "/read"), snoop, null).andExpect(status().isNotFound());
        send(post("/api/notifications/" + notificationId + "/read"), dev, null).andExpect(status().isOk());
    }

    @Test
    void deletingProjectCascadesToItsTasks() throws Exception {
        Account owner = register("cascade");
        long org = createOrg(owner, "Cascade Org");
        long project = createProject(owner, org, "Doomed");
        long task = createTask(owner, org, project, "Goes with it", "");

        send(delete("/api/orgs/" + org + "/projects/" + project), owner, null).andExpect(status().isNoContent());

        get(owner, "/api/orgs/" + org + "/tasks/" + task).andExpect(status().isNotFound());
        get(owner, "/api/orgs/" + org + "/projects/" + project).andExpect(status().isNotFound());
    }

    @Test
    void duplicateProjectNamesAreRejectedPerOrganizationOnly() throws Exception {
        Account a = register("dupA");
        Account b = register("dupB");
        long orgA = createOrg(a, "Dup Org A");
        long orgB = createOrg(b, "Dup Org B");
        createProject(a, orgA, "Same Name");

        send(post("/api/orgs/" + orgA + "/projects"), a, "{\"name\":\"same name\"}").andExpect(status().isConflict());
        send(post("/api/orgs/" + orgB + "/projects"), b, "{\"name\":\"Same Name\"}").andExpect(status().isCreated());
    }
}
