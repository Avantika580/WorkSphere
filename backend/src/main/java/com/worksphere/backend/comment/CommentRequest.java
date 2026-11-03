package com.worksphere.backend.comment;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CommentRequest(
        @NotBlank(message = "Comment body is required")
        @Size(max = 2000, message = "Comment cannot exceed 2000 characters")
        String body
) {
}
