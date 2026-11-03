package com.worksphere.backend.task;

import com.worksphere.backend.activity.ActivityService;
import com.worksphere.backend.event.EventPublisher;
import com.worksphere.backend.exception.BadRequestException;
import com.worksphere.backend.exception.ConflictException;
import com.worksphere.backend.exception.ForbiddenException;
import com.worksphere.backend.exception.ResourceNotFoundException;
import com.worksphere.backend.organization.Membership;
import com.worksphere.backend.organization.MembershipRepository;
import com.worksphere.backend.organization.Role;
import com.worksphere.backend.organization.TenantAccessService;
import com.worksphere.backend.project.Project;
import com.worksphere.backend.project.ProjectRepository;
import com.worksphere.backend.user.User;
import com.worksphere.backend.user.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TaskServiceTest {

    private static final Long ORG = 10L;
    private static final Long ACTOR = 1L;
    private static final Long OTHER = 2L;

    @Mock private TaskRepository tasks;
    @Mock private ProjectRepository projects;
    @Mock private MembershipRepository memberships;
    @Mock private UserRepository users;
    @Mock private IdempotencyKeyRepository idempotency;
    @Mock private TenantAccessService access;
    @Mock private ActivityService activity;
    @Mock private EventPublisher events;

    @InjectMocks private TaskService service;

    private CreateTaskRequest request;

    @BeforeEach
    void setUp() {
        request = new CreateTaskRequest(5L, "  Write tests ", "desc", null, null, null);
    }

    private void projectExists() {
        when(projects.findByIdAndOrganizationId(5L, ORG)).thenReturn(Optional.of(mock(Project.class)));
    }

    @Test
    void createsTaskWithDefaultsAndAudit() {
        projectExists();
        when(tasks.save(any(Task.class))).thenAnswer(inv -> inv.getArgument(0));

        Task task = service.createTask(ACTOR, ORG, request, null);

        assertEquals("Write tests", task.getTitle());
        assertEquals(TaskStatus.TODO, task.getStatus());
        assertEquals(TaskPriority.MEDIUM, task.getPriority());
        assertEquals(ACTOR, task.getCreatedBy());
        verify(activity).record(eq(ORG), eq(ACTOR), eq(ActivityService.TASK), any(), eq("TASK_CREATED"), eq("Write tests"));
        verifyNoInteractions(events); // unassigned => nobody to notify
    }

    @Test
    void rejectsProjectFromAnotherOrganization() {
        when(projects.findByIdAndOrganizationId(5L, ORG)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> service.createTask(ACTOR, ORG, request, null));
        verify(tasks, never()).save(any());
    }

    @Test
    void rejectsAssigneeOutsideOrganization() {
        projectExists();
        when(memberships.existsByOrganizationIdAndUserId(ORG, 99L)).thenReturn(false);
        CreateTaskRequest bad = new CreateTaskRequest(5L, "T", null, null, null, 99L);

        assertThrows(BadRequestException.class, () -> service.createTask(ACTOR, ORG, bad, null));
        verify(tasks, never()).save(any());
    }

    @Test
    void assigningToSomeoneElsePublishesNotificationEvent() {
        projectExists();
        when(memberships.existsByOrganizationIdAndUserId(ORG, OTHER)).thenReturn(true);
        when(tasks.save(any(Task.class))).thenAnswer(inv -> inv.getArgument(0));
        when(users.findById(ACTOR)).thenReturn(Optional.of(new User("a@b.com", "h", "Ada")));
        CreateTaskRequest assigned = new CreateTaskRequest(5L, "Ship it", null, TaskPriority.HIGH, null, OTHER);

        service.createTask(ACTOR, ORG, assigned, null);

        verify(events).publish(eq(EventPublisher.TASK_ASSIGNED), eq(ORG), eq(ACTOR), eq(OTHER), any(),
                eq("Ada assigned you to \"Ship it\""));
    }

    @Test
    void selfAssignmentDoesNotNotify() {
        projectExists();
        when(memberships.existsByOrganizationIdAndUserId(ORG, ACTOR)).thenReturn(true);
        when(tasks.save(any(Task.class))).thenAnswer(inv -> inv.getArgument(0));
        CreateTaskRequest self = new CreateTaskRequest(5L, "Mine", null, null, null, ACTOR);

        service.createTask(ACTOR, ORG, self, null);

        verifyNoInteractions(events);
    }

    // ---- idempotency ----

    @Test
    void retryWithSameIdempotencyKeyReturnsOriginalTaskWithoutCreatingAnother() {
        Task original = new Task(ORG, 5L, "Original", null, TaskPriority.LOW, null, null, ACTOR);
        IdempotencyKey stored = mock(IdempotencyKey.class);
        when(stored.getResourceId()).thenReturn(77L);
        when(idempotency.claim(ACTOR, "key-1", "TASK")).thenReturn(0);
        when(idempotency.find(ACTOR, "key-1")).thenReturn(Optional.of(stored));
        when(tasks.findByIdAndOrganizationId(77L, ORG)).thenReturn(Optional.of(original));

        Task result = service.createTask(ACTOR, ORG, request, "key-1");

        assertSame(original, result);
        verify(tasks, never()).save(any());
        verify(activity, never()).record(any(), any(), anyString(), any(), anyString(), any());
    }

    @Test
    void firstRequestWithIdempotencyKeyClaimsItAndAttachesTask() {
        projectExists();
        when(idempotency.claim(ACTOR, "key-1", "TASK")).thenReturn(1);
        when(tasks.save(any(Task.class))).thenAnswer(inv -> inv.getArgument(0));

        service.createTask(ACTOR, ORG, request, "key-1");

        verify(idempotency).attachResource(eq(ACTOR), eq("key-1"), any());
    }

    @Test
    void inFlightIdempotentRequestReturnsConflict() {
        IdempotencyKey inFlight = mock(IdempotencyKey.class);
        when(inFlight.getResourceId()).thenReturn(null);
        when(idempotency.claim(ACTOR, "key-1", "TASK")).thenReturn(0);
        when(idempotency.find(ACTOR, "key-1")).thenReturn(Optional.of(inFlight));

        assertThrows(ConflictException.class, () -> service.createTask(ACTOR, ORG, request, "key-1"));
    }

    @Test
    void rejectsOversizedIdempotencyKey() {
        assertThrows(BadRequestException.class, () -> service.createTask(ACTOR, ORG, request, "x".repeat(101)));
    }

    // ---- read / update ----

    @Test
    void getTaskIsTenantScoped() {
        when(tasks.findByIdAndOrganizationId(1L, ORG)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> service.getTask(ACTOR, ORG, 1L));
    }

    @Test
    void staleVersionOnUpdateIsRejected() {
        Task task = new Task(ORG, 5L, "T", null, TaskPriority.LOW, null, null, ACTOR);
        when(tasks.findByIdAndOrganizationId(1L, ORG)).thenReturn(Optional.of(task));

        UpdateTaskRequest stale = new UpdateTaskRequest("New", null, TaskPriority.HIGH, null, null, 3L);

        assertThrows(ConflictException.class, () -> service.updateTask(ACTOR, ORG, 1L, stale));
        verify(tasks, never()).saveAndFlush(any());
    }

    @Test
    void updateChangesFieldsAndLogsAssignmentChange() {
        Task task = new Task(ORG, 5L, "T", null, TaskPriority.LOW, null, null, ACTOR);
        when(tasks.findByIdAndOrganizationId(1L, ORG)).thenReturn(Optional.of(task));
        when(memberships.existsByOrganizationIdAndUserId(ORG, OTHER)).thenReturn(true);
        when(tasks.saveAndFlush(any(Task.class))).thenAnswer(inv -> inv.getArgument(0));
        when(users.findById(ACTOR)).thenReturn(Optional.empty());

        Task result = service.updateTask(ACTOR, ORG, 1L,
                new UpdateTaskRequest(" Renamed ", "d", TaskPriority.URGENT, null, OTHER, null));

        assertEquals("Renamed", result.getTitle());
        assertEquals(TaskPriority.URGENT, result.getPriority());
        assertEquals(OTHER, result.getAssigneeId());
        verify(activity).record(eq(ORG), eq(ACTOR), eq(ActivityService.TASK), any(), eq("TASK_ASSIGNED"), anyString());
        verify(events).publish(eq(EventPublisher.TASK_ASSIGNED), eq(ORG), eq(ACTOR), eq(OTHER), any(), anyString());
    }

    @Test
    void statusChangeIsAudited() {
        Task task = new Task(ORG, 5L, "T", null, TaskPriority.LOW, null, null, ACTOR);
        when(tasks.findByIdAndOrganizationId(1L, ORG)).thenReturn(Optional.of(task));
        when(tasks.saveAndFlush(any(Task.class))).thenAnswer(inv -> inv.getArgument(0));

        Task result = service.changeStatus(ACTOR, ORG, 1L, TaskStatus.DONE, null);

        assertEquals(TaskStatus.DONE, result.getStatus());
        verify(activity).record(eq(ORG), eq(ACTOR), eq(ActivityService.TASK), any(),
                eq("TASK_STATUS_CHANGED"), eq("TODO -> DONE"));
    }

    @Test
    void unchangedStatusIsANoOp() {
        Task task = new Task(ORG, 5L, "T", null, TaskPriority.LOW, null, null, ACTOR);
        when(tasks.findByIdAndOrganizationId(1L, ORG)).thenReturn(Optional.of(task));

        service.changeStatus(ACTOR, ORG, 1L, TaskStatus.TODO, null);

        verify(tasks, never()).saveAndFlush(any());
        verifyNoInteractions(activity);
    }

    // ---- delete permissions ----

    @Test
    void memberCannotDeleteSomeoneElsesTask() {
        Task task = new Task(ORG, 5L, "T", null, TaskPriority.LOW, null, null, OTHER);
        when(access.requireMember(ACTOR, ORG)).thenReturn(new Membership(ORG, ACTOR, Role.MEMBER));
        when(tasks.findByIdAndOrganizationId(1L, ORG)).thenReturn(Optional.of(task));

        assertThrows(ForbiddenException.class, () -> service.deleteTask(ACTOR, ORG, 1L));
        verify(tasks, never()).delete(task);
    }

    @Test
    void memberCanDeleteOwnTask() {
        Task task = new Task(ORG, 5L, "T", null, TaskPriority.LOW, null, null, ACTOR);
        when(access.requireMember(ACTOR, ORG)).thenReturn(new Membership(ORG, ACTOR, Role.MEMBER));
        when(tasks.findByIdAndOrganizationId(1L, ORG)).thenReturn(Optional.of(task));

        service.deleteTask(ACTOR, ORG, 1L);

        verify(tasks).delete(task);
    }

    @Test
    void adminCanDeleteAnyTask() {
        Task task = new Task(ORG, 5L, "T", null, TaskPriority.LOW, null, null, OTHER);
        when(access.requireMember(ACTOR, ORG)).thenReturn(new Membership(ORG, ACTOR, Role.ADMIN));
        when(tasks.findByIdAndOrganizationId(1L, ORG)).thenReturn(Optional.of(task));

        service.deleteTask(ACTOR, ORG, 1L);

        verify(tasks).delete(task);
    }
}
