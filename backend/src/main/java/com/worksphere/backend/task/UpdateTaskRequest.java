package com.worksphere.backend.task;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/** Full replacement of the editable fields (PUT semantics). Status has its own endpoint. */
public record UpdateTaskRequest(
        @NotBlank(message = "Task title is required")
        @Size(max = 200, message = "Task title cannot exceed 200 characters")
        String title,

        @Size(max = 2000, message = "Description cannot exceed 2000 characters")
        String description,

        @NotNull(message = "Priority is required")
        TaskPriority priority,

        LocalDate dueDate,
        Long assigneeId,

        /** Optional optimistic-lock token: if present and stale the update is rejected with 409. */
        Long version
) {
}
