package com.worksphere.backend.project;

import com.worksphere.backend.activity.ActivityService;
import com.worksphere.backend.exception.ConflictException;
import com.worksphere.backend.exception.ForbiddenException;
import com.worksphere.backend.exception.ResourceNotFoundException;
import com.worksphere.backend.organization.Membership;
import com.worksphere.backend.organization.Role;
import com.worksphere.backend.organization.TenantAccessService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ProjectServiceTest {

    private static final Long ACTOR = 1L;
    private static final Long ORG = 10L;

    @Mock private ProjectRepository projectRepository;
    @Mock private TenantAccessService access;
    @Mock private ActivityService activity;

    @InjectMocks private ProjectService projectService;

    private Project project;

    @BeforeEach
    void setUp() {
        project = new Project(ORG, "WorkSphere", "Project management SaaS");
    }

    // ---- create ----

    @Test
    void shouldCreateProject() {
        when(projectRepository.existsByOrganizationIdAndNameIgnoreCase(ORG, "WorkSphere")).thenReturn(false);
        when(projectRepository.save(any(Project.class))).thenReturn(project);

        Project result = projectService.createProject(ACTOR, ORG, "WorkSphere", "Project management SaaS");

        assertNotNull(result);
        assertEquals("WorkSphere", result.getName());
        verify(access).requireMember(ACTOR, ORG);
        verify(projectRepository, times(1)).save(any(Project.class));
        verify(activity).record(eq(ORG), eq(ACTOR), eq(ActivityService.PROJECT), any(), eq("PROJECT_CREATED"), eq("WorkSphere"));
    }

    @Test
    void shouldTrimNameOnCreate() {
        when(projectRepository.existsByOrganizationIdAndNameIgnoreCase(ORG, "Padded")).thenReturn(false);
        when(projectRepository.save(any(Project.class))).thenAnswer(inv -> inv.getArgument(0));

        Project result = projectService.createProject(ACTOR, ORG, "  Padded  ", null);

        assertEquals("Padded", result.getName());
    }

    @Test
    void shouldRejectDuplicateProjectNameInSameOrganization() {
        when(projectRepository.existsByOrganizationIdAndNameIgnoreCase(ORG, "WorkSphere")).thenReturn(true);

        assertThrows(ConflictException.class,
                () -> projectService.createProject(ACTOR, ORG, "WorkSphere", "dup"));

        verify(projectRepository, never()).save(any());
    }

    @Test
    void shouldNotCreateProjectWhenCallerIsNotAMember() {
        when(access.requireMember(ACTOR, ORG)).thenThrow(new ResourceNotFoundException("Organization not found"));

        assertThrows(ResourceNotFoundException.class,
                () -> projectService.createProject(ACTOR, ORG, "WorkSphere", null));

        verifyNoInteractions(projectRepository);
    }

    // ---- read ----

    @Test
    void shouldGetProjectById() {
        when(projectRepository.findByIdAndOrganizationId(1L, ORG)).thenReturn(Optional.of(project));

        Project result = projectService.getProjectById(ACTOR, ORG, 1L);

        assertEquals("WorkSphere", result.getName());
        verify(access).requireMember(ACTOR, ORG);
    }

    @Test
    void shouldThrowWhenProjectNotFound() {
        when(projectRepository.findByIdAndOrganizationId(99L, ORG)).thenReturn(Optional.empty());

        ResourceNotFoundException ex = assertThrows(ResourceNotFoundException.class,
                () -> projectService.getProjectById(ACTOR, ORG, 99L));

        assertEquals("Project not found with id: 99", ex.getMessage());
    }

    @Test
    void shouldNotReturnProjectFromAnotherOrganization() {
        // The repository lookup is always scoped by organization, so a foreign id looks like "missing".
        when(projectRepository.findByIdAndOrganizationId(5L, ORG)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> projectService.getProjectById(ACTOR, ORG, 5L));
        verify(projectRepository, never()).findById(anyLong());
    }

    @Test
    void shouldReturnPagedProjects() {
        Pageable pageable = PageRequest.of(0, 10);
        Page<Project> page = new PageImpl<>(List.of(project), pageable, 1);
        when(projectRepository.findByOrganizationId(ORG, pageable)).thenReturn(page);

        Page<Project> result = projectService.getAllProjects(ACTOR, ORG, pageable);

        assertEquals(1, result.getTotalElements());
    }

    // ---- update ----

    @Test
    void shouldUpdateProject() {
        when(projectRepository.findByIdAndOrganizationId(1L, ORG)).thenReturn(Optional.of(project));
        when(projectRepository.existsByOrganizationIdAndNameIgnoreCaseAndIdNot(ORG, "Renamed", 1L)).thenReturn(false);
        when(projectRepository.saveAndFlush(any(Project.class))).thenAnswer(inv -> inv.getArgument(0));

        Project result = projectService.updateProject(ACTOR, ORG, 1L, "Renamed", "New description", null);

        assertEquals("Renamed", result.getName());
        assertEquals("New description", result.getDescription());
        verify(projectRepository).saveAndFlush(project);
    }

    @Test
    void shouldThrowWhenUpdatingMissingProject() {
        when(projectRepository.findByIdAndOrganizationId(99L, ORG)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> projectService.updateProject(ACTOR, ORG, 99L, "X", "Y", null));

        verify(projectRepository, never()).saveAndFlush(any());
    }

    @Test
    void shouldRejectStaleVersionOnUpdate() {
        // A fresh entity has a null version, so any non-null expected version is "stale".
        when(projectRepository.findByIdAndOrganizationId(1L, ORG)).thenReturn(Optional.of(project));

        assertThrows(ConflictException.class,
                () -> projectService.updateProject(ACTOR, ORG, 1L, "Renamed", "d", 7L));

        verify(projectRepository, never()).saveAndFlush(any());
    }

    @Test
    void shouldRejectRenameToExistingName() {
        when(projectRepository.findByIdAndOrganizationId(1L, ORG)).thenReturn(Optional.of(project));
        when(projectRepository.existsByOrganizationIdAndNameIgnoreCaseAndIdNot(ORG, "Taken", 1L)).thenReturn(true);

        assertThrows(ConflictException.class,
                () -> projectService.updateProject(ACTOR, ORG, 1L, "Taken", "d", null));
    }

    // ---- delete ----

    @Test
    void shouldDeleteProject() {
        when(projectRepository.findByIdAndOrganizationId(1L, ORG)).thenReturn(Optional.of(project));

        projectService.deleteProject(ACTOR, ORG, 1L);

        verify(access).requireRole(ACTOR, ORG, Role.ADMIN);
        verify(projectRepository, times(1)).delete(project);
        verify(activity).record(eq(ORG), eq(ACTOR), eq(ActivityService.PROJECT), eq(1L), eq("PROJECT_DELETED"), eq("WorkSphere"));
    }

    @Test
    void shouldThrowWhenDeletingMissingProject() {
        when(projectRepository.findByIdAndOrganizationId(99L, ORG)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> projectService.deleteProject(ACTOR, ORG, 99L));

        verify(projectRepository, never()).delete(any());
    }

    @Test
    void shouldNotDeleteProjectWhenCallerLacksAdminRole() {
        when(access.requireRole(ACTOR, ORG, Role.ADMIN)).thenThrow(new ForbiddenException("needs ADMIN"));

        assertThrows(ForbiddenException.class, () -> projectService.deleteProject(ACTOR, ORG, 1L));

        verifyNoInteractions(projectRepository);
    }
}
