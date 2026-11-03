package com.worksphere.backend.task;

import com.worksphere.backend.activity.ActivityLog;
import com.worksphere.backend.activity.ActivityResponse;
import com.worksphere.backend.activity.ActivityService;
import com.worksphere.backend.common.CurrentUser;
import com.worksphere.backend.common.PageRequests;
import com.worksphere.backend.comment.CommentRequest;
import com.worksphere.backend.comment.CommentResponse;
import com.worksphere.backend.comment.CommentService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.Set;

@RestController
@RequestMapping("/api/orgs/{orgId}/tasks")
public class TaskController {

    static final Set<String> TASK_SORT_FIELDS = Set.of("id", "title", "createdAt", "updatedAt", "dueDate");
    static final Set<String> COMMENT_SORT_FIELDS = Set.of("id", "createdAt");

    private final TaskService taskService;
    private final CommentService commentService;
    private final ActivityService activityService;

    public TaskController(TaskService taskService, CommentService commentService,
                          ActivityService activityService) {
        this.taskService = taskService;
        this.commentService = commentService;
        this.activityService = activityService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TaskResponse create(Authentication auth, @PathVariable Long orgId,
                               @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
                               @Valid @RequestBody CreateTaskRequest request) {
        return TaskResponse.from(taskService.createTask(CurrentUser.id(auth), orgId, request, idempotencyKey));
    }

    @GetMapping
    public Page<TaskResponse> search(
            Authentication auth,
            @PathVariable Long orgId,
            @RequestParam(required = false) Long projectId,
            @RequestParam(required = false) TaskStatus status,
            @RequestParam(required = false) TaskPriority priority,
            @RequestParam(required = false) Long assigneeId,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dueBefore,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "createdAt") String sortBy,
            @RequestParam(defaultValue = "desc") String direction) {

        var pageable = PageRequests.of(page, size, sortBy, direction, TASK_SORT_FIELDS);
        var filter = new TaskFilter(projectId, status, priority, assigneeId, q, dueBefore);
        return taskService.searchTasks(CurrentUser.id(auth), orgId, filter, pageable).map(TaskResponse::from);
    }

    @GetMapping("/{taskId}")
    public TaskResponse get(Authentication auth, @PathVariable Long orgId, @PathVariable Long taskId) {
        return TaskResponse.from(taskService.getTask(CurrentUser.id(auth), orgId, taskId));
    }

    @PutMapping("/{taskId}")
    public TaskResponse update(Authentication auth, @PathVariable Long orgId, @PathVariable Long taskId,
                               @Valid @RequestBody UpdateTaskRequest request) {
        return TaskResponse.from(taskService.updateTask(CurrentUser.id(auth), orgId, taskId, request));
    }

    @PatchMapping("/{taskId}/status")
    public TaskResponse changeStatus(Authentication auth, @PathVariable Long orgId, @PathVariable Long taskId,
                                     @Valid @RequestBody ChangeStatusRequest request) {
        return TaskResponse.from(taskService.changeStatus(
                CurrentUser.id(auth), orgId, taskId, request.status(), request.version()));
    }

    @DeleteMapping("/{taskId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(Authentication auth, @PathVariable Long orgId, @PathVariable Long taskId) {
        taskService.deleteTask(CurrentUser.id(auth), orgId, taskId);
    }

    // ---- comments ----

    @PostMapping("/{taskId}/comments")
    @ResponseStatus(HttpStatus.CREATED)
    public CommentResponse addComment(Authentication auth, @PathVariable Long orgId, @PathVariable Long taskId,
                                      @Valid @RequestBody CommentRequest request) {
        return CommentResponse.from(commentService.addComment(
                CurrentUser.id(auth), orgId, taskId, request.body()));
    }

    @GetMapping("/{taskId}/comments")
    public Page<CommentResponse> comments(Authentication auth, @PathVariable Long orgId, @PathVariable Long taskId,
                                          @RequestParam(defaultValue = "0") int page,
                                          @RequestParam(defaultValue = "50") int size) {
        var pageable = PageRequests.of(page, size, "createdAt", "asc", COMMENT_SORT_FIELDS);
        return commentService.listComments(CurrentUser.id(auth), orgId, taskId, pageable)
                .map(CommentResponse::from);
    }

    // ---- task history ----

    @GetMapping("/{taskId}/activity")
    public Page<ActivityResponse> history(Authentication auth, @PathVariable Long orgId, @PathVariable Long taskId,
                                          @RequestParam(defaultValue = "0") int page,
                                          @RequestParam(defaultValue = "50") int size) {
        taskService.getTask(CurrentUser.id(auth), orgId, taskId); // membership + task-in-org check
        var pageable = PageRequests.of(page, size, "createdAt", "desc", COMMENT_SORT_FIELDS);
        Page<ActivityLog> logs = activityService.forEntity(orgId, ActivityService.TASK, taskId, pageable);
        return logs.map(ActivityResponse::from);
    }
}
