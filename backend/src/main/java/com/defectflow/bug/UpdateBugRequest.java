package com.defectflow.bug;

public record UpdateBugRequest(
        String title,
        String description,
        Long projectId,
        Long assigneeId,
        String priority,
        String severity,
        String environment
) {
}
