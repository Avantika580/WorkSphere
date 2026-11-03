package com.worksphere.backend.organization;

import com.worksphere.backend.common.CurrentUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/orgs")
public class OrganizationController {

    private final OrganizationService service;

    public OrganizationController(OrganizationService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public OrganizationResponse create(Authentication auth, @Valid @RequestBody CreateOrganizationRequest request) {
        return service.create(CurrentUser.id(auth), request.name());
    }

    @GetMapping
    public List<OrganizationResponse> list(Authentication auth) {
        return service.listForUser(CurrentUser.id(auth));
    }

    @GetMapping("/{orgId}")
    public OrganizationResponse get(Authentication auth, @PathVariable Long orgId) {
        return service.get(CurrentUser.id(auth), orgId);
    }

    @GetMapping("/{orgId}/members")
    public List<MemberResponse> members(Authentication auth, @PathVariable Long orgId) {
        return service.listMembers(CurrentUser.id(auth), orgId);
    }

    @PostMapping("/{orgId}/members")
    @ResponseStatus(HttpStatus.CREATED)
    public void addMember(Authentication auth, @PathVariable Long orgId,
                          @Valid @RequestBody AddMemberRequest request) {
        service.addMember(CurrentUser.id(auth), orgId, request);
    }

    @PutMapping("/{orgId}/members/{userId}")
    public void changeRole(Authentication auth, @PathVariable Long orgId, @PathVariable Long userId,
                           @Valid @RequestBody ChangeRoleRequest request) {
        service.changeRole(CurrentUser.id(auth), orgId, userId, request.role());
    }

    @DeleteMapping("/{orgId}/members/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeMember(Authentication auth, @PathVariable Long orgId, @PathVariable Long userId) {
        service.removeMember(CurrentUser.id(auth), orgId, userId);
    }
}
