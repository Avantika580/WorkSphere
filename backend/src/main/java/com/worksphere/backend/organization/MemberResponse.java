package com.worksphere.backend.organization;

import java.time.Instant;

public record MemberResponse(Long userId, String email, String fullName, Role role, Instant joinedAt) {
}
