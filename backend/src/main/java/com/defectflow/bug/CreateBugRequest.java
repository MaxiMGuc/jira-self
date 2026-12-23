package com.defectflow.bug;

public record CreateBugRequest(
        String code,
        String title,
        String description,
        Long projectId,
        Long reporterId,
        Long assigneeId,
        String priority,
        String severity,
        String environment
) {
}
