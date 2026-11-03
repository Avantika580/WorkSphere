package com.worksphere.backend.organization;

import com.worksphere.backend.exception.ForbiddenException;
import com.worksphere.backend.exception.ResourceNotFoundException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TenantAccessServiceTest {

    @Mock private MembershipRepository memberships;
    @InjectMocks private TenantAccessService access;

    @Test
    void nonMemberSeesNotFoundNotForbidden() {
        when(memberships.findByOrganizationIdAndUserId(1L, 2L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> access.requireMember(2L, 1L));
    }

    @Test
    void memberPassesMemberCheck() {
        Membership m = new Membership(1L, 2L, Role.MEMBER);
        when(memberships.findByOrganizationIdAndUserId(1L, 2L)).thenReturn(Optional.of(m));

        assertSame(m, access.requireMember(2L, 1L));
    }

    @Test
    void memberCannotPassAdminCheck() {
        when(memberships.findByOrganizationIdAndUserId(1L, 2L))
                .thenReturn(Optional.of(new Membership(1L, 2L, Role.MEMBER)));

        assertThrows(ForbiddenException.class, () -> access.requireRole(2L, 1L, Role.ADMIN));
    }

    @Test
    void ownerPassesAdminCheck() {
        when(memberships.findByOrganizationIdAndUserId(1L, 2L))
                .thenReturn(Optional.of(new Membership(1L, 2L, Role.OWNER)));

        assertEquals(Role.OWNER, access.requireRole(2L, 1L, Role.ADMIN).getRole());
    }

    @Test
    void roleHierarchy() {
        assertTrue(Role.OWNER.atLeast(Role.ADMIN));
        assertTrue(Role.ADMIN.atLeast(Role.ADMIN));
        assertFalse(Role.MEMBER.atLeast(Role.ADMIN));
        assertTrue(Role.ADMIN.higherThan(Role.MEMBER));
        assertFalse(Role.ADMIN.higherThan(Role.ADMIN));
    }
}
