package com.worksphere.backend.project;

import java.time.Instant;

public record ProjectResponse(Long id, String name, String description, Instant createdAt, Long version) {

    public static ProjectResponse from(Project p) {
        return new ProjectResponse(p.getId(), p.getName(), p.getDescription(), p.getCreatedAt(), p.getVersion());
    }
}
