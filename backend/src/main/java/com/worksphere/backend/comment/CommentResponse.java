package com.worksphere.backend.comment;

import java.time.Instant;

public record CommentResponse(Long id, Long taskId, Long authorId, String body, Instant createdAt) {

    public static CommentResponse from(Comment c) {
        return new CommentResponse(c.getId(), c.getTaskId(), c.getAuthorId(), c.getBody(), c.getCreatedAt());
    }
}
