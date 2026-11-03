package com.worksphere.backend.task;

import java.time.Instant;
import java.time.LocalDate;

public record TaskResponse(
        Long id,
        Long projectId,
        String title,
        String description,
        TaskStatus status,
        TaskPriority priority,
        LocalDate dueDate,
        Long assigneeId,
        Long createdBy,
        Instant createdAt,
        Instant updatedAt,
        Long version
) {
    public static TaskResponse from(Task t) {
        return new TaskResponse(t.getId(), t.getProjectId(), t.getTitle(), t.getDescription(),
                t.getStatus(), t.getPriority(), t.getDueDate(), t.getAssigneeId(), t.getCreatedBy(),
                t.getCreatedAt(), t.getUpdatedAt(), t.getVersion());
    }
}
