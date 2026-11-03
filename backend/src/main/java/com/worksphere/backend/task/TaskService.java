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
import com.worksphere.backend.project.ProjectRepository;
import com.worksphere.backend.user.UserRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;

@Service
public class TaskService {

    private final TaskRepository tasks;
    private final ProjectRepository projects;
    private final MembershipRepository memberships;
    private final UserRepository users;
    private final IdempotencyKeyRepository idempotency;
    private final TenantAccessService access;
    private final ActivityService activity;
    private final EventPublisher events;

    public TaskService(TaskRepository tasks, ProjectRepository projects, MembershipRepository memberships,
                       UserRepository users, IdempotencyKeyRepository idempotency,
                       TenantAccessService access, ActivityService activity, EventPublisher events) {
        this.tasks = tasks;
        this.projects = projects;
        this.memberships = memberships;
        this.users = users;
        this.idempotency = idempotency;
        this.access = access;
        this.activity = activity;
        this.events = events;
    }

    /**
     * Creates a task. If an Idempotency-Key is supplied, retries of the same request return the
     * originally created task instead of creating duplicates.
     */
    @Transactional
    public Task createTask(Long actorId, Long orgId, CreateTaskRequest request, String idempotencyKey) {
        access.requireMember(actorId, orgId);

        if (idempotencyKey != null) {
            if (idempotencyKey.isBlank() || idempotencyKey.length() > 100) {
                throw new BadRequestException("Idempotency-Key must be 1-100 characters");
            }
            if (idempotency.claim(actorId, idempotencyKey, "TASK") == 0) {
                return replay(actorId, orgId, idempotencyKey);
            }
        }

        if (!projects.findByIdAndOrganizationId(request.projectId(), orgId).isPresent()) {
            throw new ResourceNotFoundException("Project not found with id: " + request.projectId());
        }
        requireAssigneeInOrg(orgId, request.assigneeId());

        Task task = tasks.save(new Task(orgId, request.projectId(), request.title().trim(),
                request.description(),
                request.priority() == null ? TaskPriority.MEDIUM : request.priority(),
                request.dueDate(), request.assigneeId(), actorId));

        if (idempotencyKey != null) {
            idempotency.attachResource(actorId, idempotencyKey, task.getId());
        }
        activity.record(orgId, actorId, ActivityService.TASK, task.getId(), "TASK_CREATED", task.getTitle());
        notifyAssignment(actorId, task);
        return task;
    }

    private Task replay(Long actorId, Long orgId, String key) {
        Long taskId = idempotency.find(actorId, key)
                .map(IdempotencyKey::getResourceId)
                .orElseThrow(() -> new ConflictException("Request with this Idempotency-Key is still in progress"));
        if (taskId == null) {
            throw new ConflictException("Request with this Idempotency-Key is still in progress");
        }
        return tasks.findByIdAndOrganizationId(taskId, orgId)
                .orElseThrow(() -> new ConflictException(
                        "Idempotency-Key was already used for a different organization or the task was deleted"));
    }

    @Transactional(readOnly = true)
    public Page<Task> searchTasks(Long actorId, Long orgId, TaskFilter filter, Pageable pageable) {
        access.requireMember(actorId, orgId);
        return tasks.findAll(TaskSpecifications.forOrganization(orgId, filter), pageable);
    }

    @Transactional(readOnly = true)
    public Task getTask(Long actorId, Long orgId, Long taskId) {
        access.requireMember(actorId, orgId);
        return find(orgId, taskId);
    }

    @Transactional
    public Task updateTask(Long actorId, Long orgId, Long taskId, UpdateTaskRequest request) {
        access.requireMember(actorId, orgId);
        Task task = find(orgId, taskId);
        checkVersion(task, request.version());
        requireAssigneeInOrg(orgId, request.assigneeId());

        boolean assigneeChanged = !Objects.equals(task.getAssigneeId(), request.assigneeId());
        task.setTitle(request.title().trim());
        task.setDescription(request.description());
        task.setPriority(request.priority());
        task.setDueDate(request.dueDate());
        task.setAssigneeId(request.assigneeId());

        Task saved = tasks.saveAndFlush(task);
        activity.record(orgId, actorId, ActivityService.TASK, taskId, "TASK_UPDATED", saved.getTitle());
        if (assigneeChanged) {
            activity.record(orgId, actorId, ActivityService.TASK, taskId, "TASK_ASSIGNED",
                    "assignee: " + saved.getAssigneeId());
            notifyAssignment(actorId, saved);
        }
        return saved;
    }

    @Transactional
    public Task changeStatus(Long actorId, Long orgId, Long taskId, TaskStatus newStatus, Long expectedVersion) {
        access.requireMember(actorId, orgId);
        Task task = find(orgId, taskId);
        checkVersion(task, expectedVersion);

        TaskStatus old = task.getStatus();
        if (old == newStatus) {
            return task;
        }
        task.setStatus(newStatus);
        Task saved = tasks.saveAndFlush(task);
        activity.record(orgId, actorId, ActivityService.TASK, taskId, "TASK_STATUS_CHANGED",
                old + " -> " + newStatus);
        return saved;
    }

    /** ADMIN+ may delete any task; a MEMBER may delete only tasks they created. */
    @Transactional
    public void deleteTask(Long actorId, Long orgId, Long taskId) {
        Membership membership = access.requireMember(actorId, orgId);
        Task task = find(orgId, taskId);
        if (!membership.getRole().atLeast(Role.ADMIN) && !task.getCreatedBy().equals(actorId)) {
            throw new ForbiddenException("Only the creator or an ADMIN can delete this task");
        }
        tasks.delete(task);
        activity.record(orgId, actorId, ActivityService.TASK, taskId, "TASK_DELETED", task.getTitle());
    }

    // ---- helpers ----

    private Task find(Long orgId, Long taskId) {
        return tasks.findByIdAndOrganizationId(taskId, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Task not found with id: " + taskId));
    }

    private void checkVersion(Task task, Long expected) {
        if (expected != null && !expected.equals(task.getVersion())) {
            throw new ConflictException("Task was modified by someone else (your version "
                    + expected + ", current " + task.getVersion() + ")");
        }
    }

    /** Prevents assigning a task to someone outside the tenant. */
    private void requireAssigneeInOrg(Long orgId, Long assigneeId) {
        if (assigneeId != null && !memberships.existsByOrganizationIdAndUserId(orgId, assigneeId)) {
            throw new BadRequestException("Assignee must be a member of this organization");
        }
    }

    private void notifyAssignment(Long actorId, Task task) {
        Long assignee = task.getAssigneeId();
        if (assignee == null || assignee.equals(actorId)) {
            return;
        }
        String actorName = users.findById(actorId).map(u -> u.getFullName()).orElse("Someone");
        events.publish(EventPublisher.TASK_ASSIGNED, task.getOrganizationId(), actorId, assignee,
                task.getId(), actorName + " assigned you to \"" + task.getTitle() + "\"");
    }
}
