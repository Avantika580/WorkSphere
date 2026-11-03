package com.worksphere.backend.activity;

import com.worksphere.backend.common.CurrentUser;
import com.worksphere.backend.common.PageRequests;
import com.worksphere.backend.organization.Role;
import com.worksphere.backend.organization.TenantAccessService;
import org.springframework.data.domain.Page;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.Set;

/** Organization-wide audit log: ADMIN and OWNER only. */
@RestController
@RequestMapping("/api/orgs/{orgId}/activity")
public class ActivityController {

    private static final Set<String> SORT_FIELDS = Set.of("id", "createdAt");

    private final ActivityService activityService;
    private final TenantAccessService access;

    public ActivityController(ActivityService activityService, TenantAccessService access) {
        this.activityService = activityService;
        this.access = access;
    }

    @GetMapping
    public Page<ActivityResponse> list(Authentication auth, @PathVariable Long orgId,
                                       @RequestParam(defaultValue = "0") int page,
                                       @RequestParam(defaultValue = "50") int size) {
        access.requireRole(CurrentUser.id(auth), orgId, Role.ADMIN);
        var pageable = PageRequests.of(page, size, "createdAt", "desc", SORT_FIELDS);
        return activityService.forOrganization(orgId, pageable).map(ActivityResponse::from);
    }
}




