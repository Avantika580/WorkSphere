package com.worksphere.backend.task;

import com.worksphere.backend.activity.ActivityService;
import com.worksphere.backend.comment.CommentService;
import com.worksphere.backend.exception.ConflictException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static com.worksphere.backend.support.ControllerTestSupport.mvc;
import static com.worksphere.backend.support.ControllerTestSupport.user;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
class TaskControllerTest {

    private static final String BASE = "/api/orgs/10/tasks";

    @Mock private TaskService taskService;
    @Mock private CommentService commentService;
    @Mock private ActivityService activityService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = mvc(new TaskController(taskService, commentService, activityService));
    }

    private Task task() {
        return new Task(10L, 5L, "Write tests", null, TaskPriority.HIGH, null, null, 1L);
    }

    @Test
    void createReturns201AndForwardsIdempotencyKey() throws Exception {
        when(taskService.createTask(eq(1L), eq(10L), any(CreateTaskRequest.class), eq("abc-123"))).thenReturn(task());

        mockMvc.perform(post(BASE).principal(user(1)).header("Idempotency-Key", "abc-123")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"projectId\":5,\"title\":\"Write tests\",\"priority\":\"HIGH\",\"dueDate\":\"2030-01-31\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").value("Write tests"))
                .andExpect(jsonPath("$.status").value("TODO"));
    }

    @Test
    void createWithoutTitleOrProjectReturns400() throws Exception {
        mockMvc.perform(post(BASE).principal(user(1)).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.messages").isArray());
        verifyNoInteractions(taskService);
    }

    @Test
    void invalidEnumValueReturns400() throws Exception {
        mockMvc.perform(post(BASE).principal(user(1)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"projectId\":5,\"title\":\"T\",\"priority\":\"SUPER\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void searchPassesFiltersToService() throws Exception {
        when(taskService.searchTasks(eq(1L), eq(10L), any(TaskFilter.class), any()))
                .thenReturn(new PageImpl<>(List.of(task()), PageRequest.of(0, 20), 1));

        mockMvc.perform(get(BASE).principal(user(1))
                        .param("status", "TODO").param("priority", "HIGH").param("assigneeId", "7")
                        .param("q", "tests").param("projectId", "5").param("dueBefore", "2030-12-31"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].title").value("Write tests"));

        ArgumentCaptor<TaskFilter> captor = ArgumentCaptor.forClass(TaskFilter.class);
        verify(taskService).searchTasks(eq(1L), eq(10L), captor.capture(), any());
        TaskFilter f = captor.getValue();
        assertEquals(TaskStatus.TODO, f.status());
        assertEquals(TaskPriority.HIGH, f.priority());
        assertEquals(7L, f.assigneeId());
        assertEquals("tests", f.q());
        assertEquals(5L, f.projectId());
        assertEquals("2030-12-31", f.dueBefore().toString());
    }

    @Test
    void searchWithBadStatusOrSortReturns400() throws Exception {
        mockMvc.perform(get(BASE).principal(user(1)).param("status", "NOPE")).andExpect(status().isBadRequest());
        mockMvc.perform(get(BASE).principal(user(1)).param("sortBy", "organizationId")).andExpect(status().isBadRequest());
        mockMvc.perform(get(BASE).principal(user(1)).param("dueBefore", "tomorrow")).andExpect(status().isBadRequest());
    }

    @Test
    void staleVersionOnUpdateReturns409() throws Exception {
        when(taskService.updateTask(eq(1L), eq(10L), eq(3L), any(UpdateTaskRequest.class)))
                .thenThrow(new ConflictException("modified"));

        mockMvc.perform(put(BASE + "/3").principal(user(1)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"T\",\"priority\":\"LOW\",\"version\":1}"))
                .andExpect(status().isConflict());
    }

    @Test
    void changeStatusReturns200() throws Exception {
        Task done = task();
        done.setStatus(TaskStatus.DONE);
        when(taskService.changeStatus(1L, 10L, 3L, TaskStatus.DONE, null)).thenReturn(done);

        mockMvc.perform(patch(BASE + "/3/status").principal(user(1)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DONE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DONE"));
    }

    @Test
    void deleteReturns204() throws Exception {
        mockMvc.perform(delete(BASE + "/3").principal(user(1))).andExpect(status().isNoContent());
        verify(taskService).deleteTask(1L, 10L, 3L);
    }

    @Test
    void blankCommentReturns400() throws Exception {
        mockMvc.perform(post(BASE + "/3/comments").principal(user(1)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"body\":\"   \"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(commentService);
    }
}
