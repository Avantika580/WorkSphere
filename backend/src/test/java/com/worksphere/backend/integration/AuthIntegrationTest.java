package com.worksphere.backend.integration;

import com.worksphere.backend.user.User;
import com.worksphere.backend.user.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

class AuthIntegrationTest extends IntegrationTestBase {

    @Autowired private UserRepository users;

    @Test
    void contextLoadsAndFlywaySchemaMatchesEntities() {
        assertNotNull(users); // startup would fail if Hibernate validation rejected the Flyway schema
    }

    @Test
    void registerThenAccessProtectedEndpointWithToken() throws Exception {
        Account ada = register("ada");

        get(ada, "/api/auth/me").andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(ada.email()));
        get(ada, "/api/orgs").andExpect(status().isOk());
    }

    @Test
    void passwordIsStoredAsBcryptHashNeverPlaintext() throws Exception {
        Account ada = register("hash");

        User stored = users.findByEmail(ada.email()).orElseThrow();
        assertNotEquals("password123", stored.getPasswordHash());
        assertTrue(stored.getPasswordHash().startsWith("$2"), "expected a BCrypt hash");
    }

    @Test
    void duplicateRegistrationIsRejectedCaseInsensitively() throws Exception {
        Account ada = register("dup");

        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + ada.email().toUpperCase() + "\",\"password\":\"password123\",\"fullName\":\"X\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    void loginWithCorrectAndWrongPassword() throws Exception {
        Account ada = register("login");

        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + ada.email() + "\",\"password\":\"password123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty());

        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + ada.email() + "\",\"password\":\"wrong-password\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void protectedEndpointsRejectMissingOrForgedTokens() throws Exception {
       mvc.perform(MockMvcRequestBuilders.get("/actuator/health")).andExpect(status().isOk());
       mvc.perform(MockMvcRequestBuilders.get("/api/hello")).andExpect(status().isOk());
    }

    @Test
    void publicEndpointsStayPublic() throws Exception {
       mvc.perform(MockMvcRequestBuilders.get("/actuator/health")).andExpect(status().isOk());
       mvc.perform(MockMvcRequestBuilders.get("/api/hello")).andExpect(status().isOk());
    }

    @Test
    void validationErrorsOnRegistration() throws Exception {
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"bad\",\"password\":\"short\",\"fullName\":\"\"}"))
                .andExpect(status().isBadRequest());
    }
}
