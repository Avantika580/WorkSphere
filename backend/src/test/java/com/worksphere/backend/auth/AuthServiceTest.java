package com.worksphere.backend.auth;

import com.worksphere.backend.exception.ConflictException;
import com.worksphere.backend.exception.UnauthorizedException;
import com.worksphere.backend.user.User;
import com.worksphere.backend.user.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock private UserRepository users;
    @Mock private PasswordEncoder passwordEncoder;
    @Mock private TokenService tokens;
    @InjectMocks private AuthService authService;

    @Test
    void registerHashesPasswordAndNormalizesEmail() {
        when(users.existsByEmail("ada@example.com")).thenReturn(false);
        when(passwordEncoder.encode("password123")).thenReturn("HASH");
        when(users.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
        when(tokens.issue(any(User.class))).thenReturn("jwt");
        when(tokens.lifetimeSeconds()).thenReturn(3600L);

        AuthResponse response = authService.register(new RegisterRequest("  Ada@Example.COM ", "password123", " Ada "));

        assertEquals("jwt", response.token());
        assertEquals("ada@example.com", response.user().email());
        assertEquals("Ada", response.user().fullName());
        verify(users).save(argThat(u -> u.getPasswordHash().equals("HASH") && !u.getPasswordHash().equals("password123")));
    }

    @Test
    void registerRejectsExistingEmail() {
        when(users.existsByEmail("ada@example.com")).thenReturn(true);

        assertThrows(ConflictException.class,
                () -> authService.register(new RegisterRequest("ada@example.com", "password123", "Ada")));
        verify(users, never()).save(any());
    }

    @Test
    void loginSucceedsWithCorrectPassword() {
        User user = new User("ada@example.com", "HASH", "Ada");
        when(users.findByEmail("ada@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("password123", "HASH")).thenReturn(true);
        when(tokens.issue(user)).thenReturn("jwt");
        when(tokens.lifetimeSeconds()).thenReturn(3600L);

        assertEquals("jwt", authService.login(new LoginRequest("ADA@example.com", "password123")).token());
    }

    @Test
    void loginFailsWithWrongPasswordAndUnknownUserWithSameMessage() {
        User user = new User("ada@example.com", "HASH", "Ada");
        when(users.findByEmail("ada@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("wrong", "HASH")).thenReturn(false);
        when(users.findByEmail("nobody@example.com")).thenReturn(Optional.empty());

        UnauthorizedException wrongPassword = assertThrows(UnauthorizedException.class,
                () -> authService.login(new LoginRequest("ada@example.com", "wrong")));
        UnauthorizedException unknownUser = assertThrows(UnauthorizedException.class,
                () -> authService.login(new LoginRequest("nobody@example.com", "whatever1")));

        assertEquals(wrongPassword.getMessage(), unknownUser.getMessage());
    }
}
