package com.worksphere.backend.realtime;

/** Something in an organization changed. Carries ids only, never tenant data. */
public record OrgChangedEvent(Long organizationId, String entityType, Long entityId, String action, Long actorId) {
}
