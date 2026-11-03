package com.worksphere.backend.organization;

import com.worksphere.backend.activity.ActivityService;
import com.worksphere.backend.event.EventPublisher;
import com.worksphere.backend.exception.BadRequestException;
import com.worksphere.backend.exception.ConflictException;
import com.worksphere.backend.exception.ForbiddenException;
import com.worksphere.backend.exception.ResourceNotFoundException;
import com.worksphere.backend.user.User;
import com.worksphere.backend.user.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OrganizationServiceTest {

    private static final Long ORG = 1L;
    private static final Long OWNER_ID = 100L;
    private static final Long ADMIN_ID = 200L;
    private static final Long MEMBER_ID = 300L;

    @Mock private OrganizationRepository organizations;
    @Mock private MembershipRepository memberships;
    @Mock private UserRepository users;
    @Mock private TenantAccessService access;
    @Mock private ActivityService activity;
    @Mock private EventPublisher events;
    @Mock private ApplicationEventPublisher publisher;

    @InjectMocks private OrganizationService service;

    @Test
    void creatorBecomesOwner() {
        when(organizations.save(any(Organization.class))).thenAnswer(inv -> inv.getArgument(0));
        when(memberships.save(any(Membership.class))).thenAnswer(inv -> inv.getArgument(0));

        OrganizationResponse response = service.create(OWNER_ID, "  Acme  ");

        assertEquals("Acme", response.name());
        assertEquals(Role.OWNER, response.role());
        verify(memberships).save(argThat(m -> m.getUserId().equals(OWNER_ID) && m.getRole() == Role.OWNER));
    }

    @Test
    void adminCannotAddAdmin() {
        when(access.requireRole(ADMIN_ID, ORG, Role.ADMIN)).thenReturn(new Membership(ORG, ADMIN_ID, Role.ADMIN));

        assertThrows(ForbiddenException.class,
                () -> service.addMember(ADMIN_ID, ORG, new AddMemberRequest("x@y.com", Role.ADMIN)));
        verify(memberships, never()).save(any());
    }

    @Test
    void ownerRoleCannotBeAssigned() {
        when(access.requireRole(OWNER_ID, ORG, Role.ADMIN)).thenReturn(new Membership(ORG, OWNER_ID, Role.OWNER));

        assertThrows(BadRequestException.class,
                () -> service.addMember(OWNER_ID, ORG, new AddMemberRequest("x@y.com", Role.OWNER)));
    }

    @Test
    void addMemberRequiresRegisteredUser() {
        when(access.requireRole(OWNER_ID, ORG, Role.ADMIN)).thenReturn(new Membership(ORG, OWNER_ID, Role.OWNER));
        when(users.findByEmail("ghost@y.com")).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> service.addMember(OWNER_ID, ORG, new AddMemberRequest("Ghost@Y.com", Role.MEMBER)));
    }

    @Test
    void addMemberRejectsDuplicates() {
        when(access.requireRole(OWNER_ID, ORG, Role.ADMIN)).thenReturn(new Membership(ORG, OWNER_ID, Role.OWNER));
        User target = mock(User.class);
        when(target.getId()).thenReturn(MEMBER_ID);
        when(users.findByEmail("m@y.com")).thenReturn(Optional.of(target));
        when(memberships.existsByOrganizationIdAndUserId(ORG, MEMBER_ID)).thenReturn(true);

        assertThrows(ConflictException.class,
                () -> service.addMember(OWNER_ID, ORG, new AddMemberRequest("m@y.com", Role.MEMBER)));
    }

    @Test
    void addMemberSavesMembershipAndPublishesEvent() {
        when(access.requireRole(ADMIN_ID, ORG, Role.ADMIN)).thenReturn(new Membership(ORG, ADMIN_ID, Role.ADMIN));
        User target = mock(User.class);
        when(target.getId()).thenReturn(MEMBER_ID);
        when(target.getEmail()).thenReturn("m@y.com");
        when(users.findByEmail("m@y.com")).thenReturn(Optional.of(target));
        when(memberships.existsByOrganizationIdAndUserId(ORG, MEMBER_ID)).thenReturn(false);

        service.addMember(ADMIN_ID, ORG, new AddMemberRequest("m@y.com", Role.MEMBER));

        verify(memberships).save(argThat(m -> m.getUserId().equals(MEMBER_ID) && m.getRole() == Role.MEMBER));
        verify(events).publish(eq(EventPublisher.MEMBER_ADDED), eq(ORG), eq(ADMIN_ID), eq(MEMBER_ID), eq(ORG), any());
    }

    @Test
    void ownerRoleIsImmutable() {
        Membership owner = new Membership(ORG, OWNER_ID, Role.OWNER);
        when(access.requireRole(OWNER_ID, ORG, Role.OWNER)).thenReturn(owner);
        when(memberships.findByOrganizationIdAndUserId(ORG, OWNER_ID)).thenReturn(Optional.of(owner));

        assertThrows(ForbiddenException.class, () -> service.changeRole(OWNER_ID, ORG, OWNER_ID, Role.MEMBER));
    }

    @Test
    void ownerCanPromoteMemberToAdmin() {
        Membership member = new Membership(ORG, MEMBER_ID, Role.MEMBER);
        when(access.requireRole(OWNER_ID, ORG, Role.OWNER)).thenReturn(new Membership(ORG, OWNER_ID, Role.OWNER));
        when(memberships.findByOrganizationIdAndUserId(ORG, MEMBER_ID)).thenReturn(Optional.of(member));

        service.changeRole(OWNER_ID, ORG, MEMBER_ID, Role.ADMIN);

        assertEquals(Role.ADMIN, member.getRole());
    }

    @Test
    void adminCannotRemoveAnotherAdmin() {
        when(access.requireMember(ADMIN_ID, ORG)).thenReturn(new Membership(ORG, ADMIN_ID, Role.ADMIN));
        when(memberships.findByOrganizationIdAndUserId(ORG, 201L))
                .thenReturn(Optional.of(new Membership(ORG, 201L, Role.ADMIN)));

        assertThrows(ForbiddenException.class, () -> service.removeMember(ADMIN_ID, ORG, 201L));
        verify(memberships, never()).delete(any());
    }

    @Test
    void adminCanRemoveMember() {
        Membership target = new Membership(ORG, MEMBER_ID, Role.MEMBER);
        when(access.requireMember(ADMIN_ID, ORG)).thenReturn(new Membership(ORG, ADMIN_ID, Role.ADMIN));
        when(memberships.findByOrganizationIdAndUserId(ORG, MEMBER_ID)).thenReturn(Optional.of(target));

        service.removeMember(ADMIN_ID, ORG, MEMBER_ID);

        verify(memberships).delete(target);
    }

    @Test
    void memberCanLeaveButCannotRemoveOthers() {
        Membership self = new Membership(ORG, MEMBER_ID, Role.MEMBER);
        when(access.requireMember(MEMBER_ID, ORG)).thenReturn(self);
        when(memberships.findByOrganizationIdAndUserId(ORG, MEMBER_ID)).thenReturn(Optional.of(self));
        service.removeMember(MEMBER_ID, ORG, MEMBER_ID);
        verify(memberships).delete(self);

        Membership other = new Membership(ORG, 301L, Role.MEMBER);
        when(memberships.findByOrganizationIdAndUserId(ORG, 301L)).thenReturn(Optional.of(other));
        assertThrows(ForbiddenException.class, () -> service.removeMember(MEMBER_ID, ORG, 301L));
    }

    @Test
    void ownerCanNeverBeRemoved() {
        Membership owner = new Membership(ORG, OWNER_ID, Role.OWNER);
        when(access.requireMember(OWNER_ID, ORG)).thenReturn(owner);
        when(memberships.findByOrganizationIdAndUserId(ORG, OWNER_ID)).thenReturn(Optional.of(owner));

        assertThrows(ForbiddenException.class, () -> service.removeMember(OWNER_ID, ORG, OWNER_ID));
    }
}
