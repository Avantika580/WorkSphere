package com.worksphere.backend.project;

import com.worksphere.backend.common.CurrentUser;
import com.worksphere.backend.common.PageRequests;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.Set;

@RestController
@RequestMapping("/api/orgs/{orgId}/projects")
public class ProjectController {

    static final Set<String> ALLOWED_SORT_FIELDS = Set.of("id", "name", "createdAt");

    private final ProjectService projectService;

    public ProjectController(ProjectService projectService) {
        this.projectService = projectService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ProjectResponse createProject(Authentication auth, @PathVariable Long orgId,
                                         @Valid @RequestBody ProjectRequest request) {
        return ProjectResponse.from(projectService.createProject(
                CurrentUser.id(auth), orgId, request.name(), request.description()));
    }

    @GetMapping
    public Page<ProjectResponse> getAllProjects(
            Authentication auth,
            @PathVariable Long orgId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "id") String sortBy,
            @RequestParam(defaultValue = "asc") String direction) {

        var pageable = PageRequests.of(page, size, sortBy, direction, ALLOWED_SORT_FIELDS);
        return projectService.getAllProjects(CurrentUser.id(auth), orgId, pageable)
                .map(ProjectResponse::from);
    }

    @GetMapping("/{id}")
    public ProjectResponse getProjectById(Authentication auth, @PathVariable Long orgId, @PathVariable Long id) {
        return ProjectResponse.from(projectService.getProjectById(CurrentUser.id(auth), orgId, id));
    }

    @PutMapping("/{id}")
    public ProjectResponse updateProject(Authentication auth, @PathVariable Long orgId, @PathVariable Long id,
                                         @Valid @RequestBody ProjectRequest request) {
        return ProjectResponse.from(projectService.updateProject(
                CurrentUser.id(auth), orgId, id, request.name(), request.description(), request.version()));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteProject(Authentication auth, @PathVariable Long orgId, @PathVariable Long id) {
        projectService.deleteProject(CurrentUser.id(auth), orgId, id);
    }
}
