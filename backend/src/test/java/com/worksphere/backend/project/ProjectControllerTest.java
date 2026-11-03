package com.worksphere.backend.project;

import com.worksphere.backend.exception.ConflictException;
import com.worksphere.backend.exception.ForbiddenException;
import com.worksphere.backend.exception.ResourceNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static com.worksphere.backend.support.ControllerTestSupport.mvc;
import static com.worksphere.backend.support.ControllerTestSupport.user;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
class ProjectControllerTest {

    private static final String BASE = "/api/orgs/10/projects";

    @Mock private ProjectService projectService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = mvc(new ProjectController(projectService));
    }

    private Project project(String name) {
        return new Project(10L, name, "desc");
    }

    @Test
    void createReturns201WithBody() throws Exception {
        when(projectService.createProject(eq(1L), eq(10L), eq("WorkSphere"), eq("desc"))).thenReturn(project("WorkSphere"));

        mockMvc.perform(post(BASE).principal(user(1)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"WorkSphere\",\"description\":\"desc\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("WorkSphere"));
    }

    @Test
    void createWithBlankNameReturns400WithValidationMessages() throws Exception {
        mockMvc.perform(post(BASE).principal(user(1)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\",\"description\":\"Testing validation\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.messages").isArray());
        verifyNoInteractions(projectService);
    }

    @Test
    void createWithTooShortNameReturns400() throws Exception {
        mockMvc.perform(post(BASE).principal(user(1)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"ab\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void createWithTooLongDescriptionReturns400() throws Exception {
        String longDescription = "x".repeat(501);
        mockMvc.perform(post(BASE).principal(user(1)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Valid name\",\"description\":\"" + longDescription + "\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void malformedJsonReturns400() throws Exception {
        mockMvc.perform(post(BASE).principal(user(1)).contentType(MediaType.APPLICATION_JSON).content("{not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Request body contains invalid JSON"));
    }

    @Test
    void duplicateNameReturns409() throws Exception {
        when(projectService.createProject(any(), any(), any(), any())).thenThrow(new ConflictException("exists"));

        mockMvc.perform(post(BASE).principal(user(1)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"WorkSphere\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    void getByIdReturns200() throws Exception {
        when(projectService.getProjectById(1L, 10L, 5L)).thenReturn(project("WorkSphere"));

        mockMvc.perform(get(BASE + "/5").principal(user(1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("WorkSphere"));
    }

    @Test
    void getMissingReturns404() throws Exception {
        when(projectService.getProjectById(1L, 10L, 99L))
                .thenThrow(new ResourceNotFoundException("Project not found with id: 99"));

        mockMvc.perform(get(BASE + "/99").principal(user(1)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Project not found with id: 99"));
    }

    @Test
    void nonNumericIdReturns400() throws Exception {
        mockMvc.perform(get(BASE + "/abc").principal(user(1)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void listReturnsPage() throws Exception {
        when(projectService.getAllProjects(eq(1L), eq(10L), any()))
                .thenReturn(new PageImpl<>(List.of(project("A project")), PageRequest.of(0, 10), 1));

        mockMvc.perform(get(BASE).principal(user(1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].name").value("A project"))
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void invalidPaginationAndSortingReturn400() throws Exception {
        mockMvc.perform(get(BASE).principal(user(1)).param("page", "-1")).andExpect(status().isBadRequest());
        mockMvc.perform(get(BASE).principal(user(1)).param("size", "1000")).andExpect(status().isBadRequest());
        mockMvc.perform(get(BASE).principal(user(1)).param("sortBy", "password")).andExpect(status().isBadRequest());
        mockMvc.perform(get(BASE).principal(user(1)).param("direction", "up")).andExpect(status().isBadRequest());
        verify(projectService, never()).getAllProjects(any(), any(), any());
    }

    @Test
    void updateReturns200() throws Exception {
        when(projectService.updateProject(eq(1L), eq(10L), eq(5L), eq("Renamed"), any(), any()))
                .thenReturn(project("Renamed"));

        mockMvc.perform(put(BASE + "/5").principal(user(1)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Renamed\",\"description\":\"d\",\"version\":0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Renamed"));
    }

    @Test
    void deleteReturns204() throws Exception {
        mockMvc.perform(delete(BASE + "/5").principal(user(1)))
                .andExpect(status().isNoContent());
        verify(projectService).deleteProject(1L, 10L, 5L);
    }

    @Test
    void deleteWithoutAdminRoleReturns403() throws Exception {
        doThrow(new ForbiddenException("needs ADMIN")).when(projectService).deleteProject(1L, 10L, 5L);

        mockMvc.perform(delete(BASE + "/5").principal(user(1)))
                .andExpect(status().isForbidden());
    }

    @Test
    void deleteMissingReturns404() throws Exception {
        doThrow(new ResourceNotFoundException("missing")).when(projectService).deleteProject(1L, 10L, 99L);

        mockMvc.perform(delete(BASE + "/99").principal(user(1)))
                .andExpect(status().isNotFound());
    }

    @Test
    void unsupportedMethodReturns405NotA500() throws Exception {
        mockMvc.perform(patch(BASE + "/5").principal(user(1)))
                .andExpect(status().isMethodNotAllowed());
    }
}
