package com.defectflow.bug;

import com.defectflow.user.User;

import java.time.Instant;

public record BugCommentResponse(
        Long id,
        String body,
        String authorName,
        Instant createdAt
) {

    public static BugCommentResponse from(BugComment comment) {
        User author = comment.getAuthor();
        return new BugCommentResponse(
                comment.getId(),
                comment.getBody(),
                author == null ? "" : author.getFullName(),
                comment.getCreatedAt()
        );
    }
}
