package com.worksphere.backend.organization;

import com.worksphere.backend.exception.ForbiddenException;
import com.worksphere.backend.exception.ResourceNotFoundException;
import org.springframework.stereotype.Service;

/**
 * The single choke point for tenant isolation + RBAC. Every service method that touches
 * tenant data calls this first.
 *
 * Non-members get 404 (not 403) so the API never confirms that someone else's organization exists.
 */
@Service
public class TenantAccessService {

    private final MembershipRepository memberships;

    public TenantAccessService(MembershipRepository memberships) {
        this.memberships = memberships;
    }

    public Membership requireMember(Long userId, Long organizationId) {
        return memberships.findByOrganizationIdAndUserId(organizationId, userId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Organization not found with id: " + organizationId));
    }

    public Membership requireRole(Long userId, Long organizationId, Role minimum) {
        Membership membership = requireMember(userId, organizationId);
        if (!membership.getRole().atLeast(minimum)) {
            throw new ForbiddenException("This action requires the " + minimum + " role or higher");
        }
        return membership;
    }
}
