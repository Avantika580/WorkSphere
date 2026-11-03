package com.worksphere.backend.integration;

import org.junit.jupiter.api.Test;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class RbacIntegrationTest extends IntegrationTestBase {

    @Test
    void rolesControlWhatEachMemberCanDo() throws Exception {
        Account owner = register("owner");
        Account admin = register("admin");
        Account member = register("member");
        long org = createOrg(owner, "Role Org");
        addMember(owner, org, admin, "ADMIN");
        addMember(owner, org, member, "MEMBER");
        long project = createProject(member, org, "Member project"); // members may create projects

        String base = "/api/orgs/" + org;
        // MEMBER: no delete, no audit log, no membership management
        send(delete(base + "/projects/" + project), member, null).andExpect(status().isForbidden());
        get(member, base + "/activity").andExpect(status().isForbidden());
        Account newcomer = register("newcomer");
        send(post(base + "/members"), member,
                "{\"email\":\"" + newcomer.email() + "\",\"role\":\"MEMBER\"}").andExpect(status().isForbidden());

        // ADMIN: audit log yes, add MEMBER yes, add ADMIN no
        get(admin, base + "/activity").andExpect(status().isOk());
        send(post(base + "/members"), admin,
                "{\"email\":\"" + newcomer.email() + "\",\"role\":\"MEMBER\"}").andExpect(status().isCreated());
        Account other = register("other");
        send(post(base + "/members"), admin,
                "{\"email\":\"" + other.email() + "\",\"role\":\"ADMIN\"}").andExpect(status().isForbidden());
        // ...and ADMIN can delete projects
        send(delete(base + "/projects/" + project), admin, null).andExpect(status().isNoContent());

        // OWNER-only: changing roles
        send(put(base + "/members/" + member.id()), admin, "{\"role\":\"ADMIN\"}").andExpect(status().isForbidden());
        send(put(base + "/members/" + member.id()), owner, "{\"role\":\"ADMIN\"}").andExpect(status().isOk());
    }

    @Test
    void ownerCannotBeDemotedRemovedOrDuplicated() throws Exception {
        Account owner = register("owner2");
        Account admin = register("admin2");
        long org = createOrg(owner, "Role Org 2");
        addMember(owner, org, admin, "ADMIN");
        String base = "/api/orgs/" + org;

        send(put(base + "/members/" + owner.id()), owner, "{\"role\":\"MEMBER\"}").andExpect(status().isForbidden());
        send(delete(base + "/members/" + owner.id()), admin, null).andExpect(status().isForbidden());
        send(put(base + "/members/" + admin.id()), owner, "{\"role\":\"OWNER\"}").andExpect(status().isBadRequest());
    }

    @Test
    void memberCanOnlyDeleteTheirOwnTasks() throws Exception {
        Account owner = register("owner3");
        Account member = register("member3");
        long org = createOrg(owner, "Role Org 3");
        addMember(owner, org, member, "MEMBER");
        long project = createProject(owner, org, "Proj");
        long ownersTask = createTask(owner, org, project, "Owner task", "");
        long membersTask = createTask(member, org, project, "Member task", "");
        String base = "/api/orgs/" + org + "/tasks/";

        send(delete(base + ownersTask), member, null).andExpect(status().isForbidden());
        send(delete(base + membersTask), member, null).andExpect(status().isNoContent());
        send(delete(base + ownersTask), owner, null).andExpect(status().isNoContent());
    }

    @Test
    void duplicateMembershipAndUnknownEmailAreRejected() throws Exception {
        Account owner = register("owner4");
        Account member = register("member4");
        long org = createOrg(owner, "Role Org 4");
        addMember(owner, org, member, "MEMBER");

        send(post("/api/orgs/" + org + "/members"), owner,
                "{\"email\":\"" + member.email() + "\",\"role\":\"MEMBER\"}").andExpect(status().isConflict());
        send(post("/api/orgs/" + org + "/members"), owner,
                "{\"email\":\"nobody-here@example.com\",\"role\":\"MEMBER\"}").andExpect(status().isNotFound());
    }
}
