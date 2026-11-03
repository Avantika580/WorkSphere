package com.worksphere.backend.activity;

import java.time.Instant;

public record ActivityResponse(Long id, Long actorId, String entityType, Long entityId,
                               String action, String details, Instant createdAt) {

    public static ActivityResponse from(ActivityLog a) {
        return new ActivityResponse(a.getId(), a.getActorId(), a.getEntityType(), a.getEntityId(),
                a.getAction(), a.getDetails(), a.getCreatedAt());
    }
}
