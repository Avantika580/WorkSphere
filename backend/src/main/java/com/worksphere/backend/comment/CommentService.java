package com.worksphere.backend.comment;

import com.worksphere.backend.activity.ActivityService;
import com.worksphere.backend.event.EventPublisher;
import com.worksphere.backend.exception.ResourceNotFoundException;
import com.worksphere.backend.organization.TenantAccessService;
import com.worksphere.backend.task.Task;
import com.worksphere.backend.task.TaskRepository;
import com.worksphere.backend.user.UserRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;
import java.util.stream.Stream;

@Service
public class CommentService {

    private final CommentRepository comments;
    private final TaskRepository tasks;
    private final UserRepository users;
    private final TenantAccessService access;
    private final ActivityService activity;
    private final EventPublisher events;

    public CommentService(CommentRepository comments, TaskRepository tasks, UserRepository users,
                          TenantAccessService access, ActivityService activity, EventPublisher events) {
        this.comments = comments;
        this.tasks = tasks;
        this.users = users;
        this.access = access;
        this.activity = activity;
        this.events = events;
    }

    @Transactional
    public Comment addComment(Long actorId, Long orgId, Long taskId, String body) {
        access.requireMember(actorId, orgId);
        Task task = findTask(orgId, taskId);

        Comment saved = comments.save(new Comment(orgId, taskId, actorId, body.trim()));
        activity.record(orgId, actorId, ActivityService.TASK, taskId, "COMMENT_ADDED", null);

        // Notify the assignee and the creator (each once, never the author).
        String actorName = users.findById(actorId).map(u -> u.getFullName()).orElse("Someone");
        Stream.of(task.getAssigneeId(), task.getCreatedBy())
                .filter(Objects::nonNull)
                .filter(id -> !id.equals(actorId))
                .distinct()
                .forEach(recipient -> events.publish(EventPublisher.COMMENT_ADDED, orgId, actorId, recipient,
                        taskId, actorName + " commented on \"" + task.getTitle() + "\""));
        return saved;
    }

    @Transactional(readOnly = true)
    public Page<Comment> listComments(Long actorId, Long orgId, Long taskId, Pageable pageable) {
        access.requireMember(actorId, orgId);
        findTask(orgId, taskId);
        return comments.findByOrganizationIdAndTaskId(orgId, taskId, pageable);
    }

    private Task findTask(Long orgId, Long taskId) {
        return tasks.findByIdAndOrganizationId(taskId, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Task not found with id: " + taskId));
    }
}
