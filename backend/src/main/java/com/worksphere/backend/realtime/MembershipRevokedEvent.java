package com.worksphere.backend.realtime;

/** The user is no longer a member: their live subscriptions to the organization must end. */
public record MembershipRevokedEvent(Long organizationId, Long userId) {
}
