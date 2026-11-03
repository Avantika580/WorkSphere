package com.worksphere.backend.auth;

import com.worksphere.backend.exception.ConflictException;
import com.worksphere.backend.exception.UnauthorizedException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static com.worksphere.backend.support.ControllerTestSupport.mvc;
import static com.worksphere.backend.support.ControllerTestSupport.user;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
class AuthControllerTest {

    @Mock private AuthService authService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = mvc(new AuthController(authService));
    }

    private AuthResponse ok() {
        return new AuthResponse("jwt", "Bearer", 3600, new UserResponse(1L, "ada@example.com", "Ada"));
    }

    @Test
    void registerReturns201() throws Exception {
        when(authService.register(any())).thenReturn(ok());

        mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"ada@example.com\",\"password\":\"password123\",\"fullName\":\"Ada\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.token").value("jwt"))
                .andExpect(jsonPath("$.user.email").value("ada@example.com"))
                .andExpect(jsonPath("$.user.passwordHash").doesNotExist());
    }

    @Test
    void registerValidatesEmailAndPassword() throws Exception {
        mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"not-an-email\",\"password\":\"short\",\"fullName\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.messages.length()").value(3));
        verifyNoInteractions(authService);
    }

    @Test
    void duplicateEmailReturns409() throws Exception {
        when(authService.register(any())).thenThrow(new ConflictException("exists"));

        mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"ada@example.com\",\"password\":\"password123\",\"fullName\":\"Ada\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    void badCredentialsReturn401() throws Exception {
        when(authService.login(any())).thenThrow(new UnauthorizedException("Invalid email or password"));

        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"ada@example.com\",\"password\":\"wrongwrong\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid email or password"));
    }

    @Test
    void meReturnsCurrentUser() throws Exception {
        when(authService.me(1L)).thenReturn(new UserResponse(1L, "ada@example.com", "Ada"));

        mockMvc.perform(get("/api/auth/me").principal(user(1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Ada"));
    }
}
