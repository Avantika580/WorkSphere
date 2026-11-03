package com.worksphere.backend.task;

import java.time.LocalDate;

public record TaskFilter(
        Long projectId,
        TaskStatus status,
        TaskPriority priority,
        Long assigneeId,
        String q,
        LocalDate dueBefore
) {
    public static TaskFilter none() {
        return new TaskFilter(null, null, null, null, null, null);
    }
}
