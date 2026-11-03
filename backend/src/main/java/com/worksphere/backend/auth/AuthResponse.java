package com.worksphere.backend.auth;

public record AuthResponse(String token, String tokenType, long expiresInSeconds, UserResponse user) {
}
