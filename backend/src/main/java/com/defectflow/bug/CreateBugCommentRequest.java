package com.defectflow.bug;

public record CreateBugCommentRequest(
        String body,
        Long authorId
) {
}
