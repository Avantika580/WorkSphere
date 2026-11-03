package com.worksphere.backend.project;

import com.worksphere.backend.activity.ActivityService;
import com.worksphere.backend.exception.ConflictException;
import com.worksphere.backend.exception.ResourceNotFoundException;
import com.worksphere.backend.organization.Role;
import com.worksphere.backend.organization.TenantAccessService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ProjectService {

    private final ProjectRepository projectRepository;
    private final TenantAccessService access;
    private final ActivityService activity;

    public ProjectService(ProjectRepository projectRepository, TenantAccessService access,
                          ActivityService activity) {
        this.projectRepository = projectRepository;
        this.access = access;
        this.activity = activity;
    }

    // CREATE (any member)
    @Transactional
    public Project createProject(Long actorId, Long orgId, String name, String description) {
        access.requireMember(actorId, orgId);
        String cleanName = name.trim();
        if (projectRepository.existsByOrganizationIdAndNameIgnoreCase(orgId, cleanName)) {
            throw new ConflictException("A project named '" + cleanName + "' already exists");
        }
        Project saved = projectRepository.save(new Project(orgId, cleanName, description));
        activity.record(orgId, actorId, ActivityService.PROJECT, saved.getId(), "PROJECT_CREATED", cleanName);
        return saved;
    }

    // READ ALL (paginated, tenant-scoped)
    @Transactional(readOnly = true)
    public Page<Project> getAllProjects(Long actorId, Long orgId, Pageable pageable) {
        access.requireMember(actorId, orgId);
        return projectRepository.findByOrganizationId(orgId, pageable);
    }

    // READ BY ID
    @Transactional(readOnly = true)
    public Project getProjectById(Long actorId, Long orgId, Long id) {
        access.requireMember(actorId, orgId);
        return find(orgId, id);
    }

    // UPDATE (any member)
    @Transactional
    public Project updateProject(Long actorId, Long orgId, Long id, String name, String description,
                                 Long expectedVersion) {
        access.requireMember(actorId, orgId);
        Project project = find(orgId, id);

        if (expectedVersion != null && !expectedVersion.equals(project.getVersion())) {
            throw new ConflictException("Project was modified by someone else (your version "
                    + expectedVersion + ", current " + project.getVersion() + ")");
        }
        String cleanName = name.trim();
        if (projectRepository.existsByOrganizationIdAndNameIgnoreCaseAndIdNot(orgId, cleanName, id)) {
            throw new ConflictException("A project named '" + cleanName + "' already exists");
        }
        project.setName(cleanName);
        project.setDescription(description);
        // saveAndFlush so a concurrent @Version conflict surfaces here and the response carries the new version.
        Project saved = projectRepository.saveAndFlush(project);
        activity.record(orgId, actorId, ActivityService.PROJECT, id, "PROJECT_UPDATED", cleanName);
        return saved;
    }

    // DELETE (ADMIN+). Tasks and comments are removed by ON DELETE CASCADE.
    @Transactional
    public void deleteProject(Long actorId, Long orgId, Long id) {
        access.requireRole(actorId, orgId, Role.ADMIN);
        Project project = find(orgId, id);
        projectRepository.delete(project);
        activity.record(orgId, actorId, ActivityService.PROJECT, id, "PROJECT_DELETED", project.getName());
    }

    private Project find(Long orgId, Long id) {
        return projectRepository.findByIdAndOrganizationId(id, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Project not found with id: " + id));
    }
}
