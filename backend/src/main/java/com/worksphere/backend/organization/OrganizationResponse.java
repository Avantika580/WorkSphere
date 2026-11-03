package com.worksphere.backend.organization;

import java.time.Instant;

/** An organization as seen by one user, including that user's role in it. */
public record OrganizationResponse(Long id, String name, Role role, Instant createdAt) {
}
