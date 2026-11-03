package com.worksphere.backend.task;

import jakarta.validation.constraints.NotNull;

public record ChangeStatusRequest(
        @NotNull(message = "Status is required") TaskStatus status,
        Long version
) {
}
