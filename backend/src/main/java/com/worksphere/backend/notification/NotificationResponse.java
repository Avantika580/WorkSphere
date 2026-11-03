package com.worksphere.backend.notification;

import java.time.Instant;

public record NotificationResponse(Long id, Long organizationId, String message, boolean read, Instant createdAt) {

    public static NotificationResponse from(Notification n) {
        return new NotificationResponse(n.getId(), n.getOrganizationId(), n.getMessage(), n.isRead(), n.getCreatedAt());
    }
}
