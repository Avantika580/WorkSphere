package com.worksphere.backend.organization;

import com.worksphere.backend.activity.ActivityService;
import com.worksphere.backend.auth.AuthService;
import com.worksphere.backend.event.EventPublisher;
import com.worksphere.backend.exception.BadRequestException;
import com.worksphere.backend.exception.ConflictException;
import com.worksphere.backend.exception.ForbiddenException;
import com.worksphere.backend.exception.ResourceNotFoundException;
import com.worksphere.backend.realtime.MembershipRevokedEvent;
import com.worksphere.backend.user.User;
import com.worksphere.backend.user.UserRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class OrganizationService {

    private final OrganizationRepository organizations;
    private final MembershipRepository memberships;
    private final UserRepository users;
    private final TenantAccessService access;
    private final ActivityService activity;
    private final EventPublisher events;
    private final ApplicationEventPublisher publisher;

    public OrganizationService(OrganizationRepository organizations, MembershipRepository memberships,
                               UserRepository users, TenantAccessService access,
                               ActivityService activity, EventPublisher events,
                               ApplicationEventPublisher publisher) {
        this.organizations = organizations;
        this.memberships = memberships;
        this.users = users;
        this.access = access;
        this.activity = activity;
        this.events = events;
        this.publisher = publisher;
    }

    /** The creator becomes the OWNER, atomically with the organization row. */
    @Transactional
    public OrganizationResponse create(Long userId, String name) {
        Organization org = organizations.save(new Organization(name.trim(), userId));
        Membership owner = memberships.save(new Membership(org.getId(), userId, Role.OWNER));
        activity.record(org.getId(), userId, ActivityService.ORGANIZATION, org.getId(),
                "ORGANIZATION_CREATED", org.getName());
        return new OrganizationResponse(org.getId(), org.getName(), owner.getRole(), org.getCreatedAt());
    }

    @Transactional(readOnly = true)
    public List<OrganizationResponse> listForUser(Long userId) {
        return organizations.findAllForUser(userId);
    }

    @Transactional(readOnly = true)
    public OrganizationResponse get(Long userId, Long orgId) {
        Membership membership = access.requireMember(userId, orgId);
        Organization org = organizations.findById(orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Organization not found with id: " + orgId));
        return new OrganizationResponse(org.getId(), org.getName(), membership.getRole(), org.getCreatedAt());
    }

    @Transactional(readOnly = true)
    public List<MemberResponse> listMembers(Long userId, Long orgId) {
        access.requireMember(userId, orgId);
        return memberships.findMembers(orgId);
    }

    @Transactional
    public void addMember(Long actorId, Long orgId, AddMemberRequest request) {
        Membership actor = access.requireRole(actorId, orgId, Role.ADMIN);

        if (request.role() == Role.OWNER) {
            throw new BadRequestException("An organization has a single OWNER; it cannot be assigned");
        }
        // Only the owner may mint admins; admins can only add plain members.
        if (request.role() == Role.ADMIN && actor.getRole() != Role.OWNER) {
            throw new ForbiddenException("Only the OWNER can add ADMIN members");
        }

        User target = users.findByEmail(AuthService.normalizeEmail(request.email()))
                .orElseThrow(() -> new ResourceNotFoundException("No registered user with that email"));
        if (memberships.existsByOrganizationIdAndUserId(orgId, target.getId())) {
            throw new ConflictException("User is already a member of this organization");
        }

        memberships.save(new Membership(orgId, target.getId(), request.role()));
        activity.record(orgId, actorId, ActivityService.ORGANIZATION, orgId, "MEMBER_ADDED",
                target.getEmail() + " as " + request.role());
        events.publish(EventPublisher.MEMBER_ADDED, orgId, actorId, target.getId(), orgId,
                "You were added to the organization as " + request.role());
    }

    @Transactional
    public void changeRole(Long actorId, Long orgId, Long targetUserId, Role newRole) {
        access.requireRole(actorId, orgId, Role.OWNER);
        if (newRole == Role.OWNER) {
            throw new BadRequestException("The OWNER role cannot be assigned");
        }
        Membership target = memberships.findByOrganizationIdAndUserId(orgId, targetUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Member not found"));
        if (target.getRole() == Role.OWNER) {
            throw new ForbiddenException("The OWNER's role cannot be changed");
        }
        Role old = target.getRole();
        target.setRole(newRole);
        activity.record(orgId, actorId, ActivityService.ORGANIZATION, orgId, "MEMBER_ROLE_CHANGED",
                "user " + targetUserId + ": " + old + " -> " + newRole);
    }

    @Transactional
    public void removeMember(Long actorId, Long orgId, Long targetUserId) {
        Membership actor = access.requireMember(actorId, orgId);
        Membership target = memberships.findByOrganizationIdAndUserId(orgId, targetUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Member not found"));

        if (target.getRole() == Role.OWNER) {
            throw new ForbiddenException("The OWNER cannot be removed");
        }
        boolean leavingSelf = actorId.equals(targetUserId);
        if (!leavingSelf) {
            if (!actor.getRole().atLeast(Role.ADMIN)) {
                throw new ForbiddenException("This action requires the ADMIN role or higher");
            }
            if (!actor.getRole().higherThan(target.getRole())) {
                throw new ForbiddenException("You cannot remove a member with an equal or higher role");
            }
        }
        memberships.delete(target);
        activity.record(orgId, actorId, ActivityService.ORGANIZATION, orgId,
                leavingSelf ? "MEMBER_LEFT" : "MEMBER_REMOVED", "user " + targetUserId);
        // Ends the removed user's live subscriptions once this transaction commits.
        publisher.publishEvent(new MembershipRevokedEvent(orgId, targetUserId));
    }
}
