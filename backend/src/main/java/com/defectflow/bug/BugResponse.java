package com.defectflow.bug;

import com.defectflow.project.Project;
import com.defectflow.user.User;

import java.time.Instant;

public record BugResponse(
        Long id,
        String code,
        String title,
        String description,
        Long projectId,
        String projectName,
        Long projectOwnerId,
        String status,
        String priority,
        String severity,
        Long assigneeId,
        String assigneeName,
        Long reporterId,
        String reporterName,
        String environment,
        Instant createdAt,
        Instant updatedAt
) {

    public static BugResponse from(Bug bug) {
        Project project = bug.getProject();
        User reporter = bug.getReporter();
        User assignee = bug.getAssignee();
        User owner = project == null ? null : project.getOwner();
        return new BugResponse(
                bug.getId(),
                bug.getCode(),
                bug.getTitle(),
                bug.getDescription(),
                project == null ? null : project.getId(),
                project == null ? null : project.getName(),
                owner == null ? null : owner.getId(),
                bug.getStatus(),
                bug.getPriority(),
                bug.getSeverity(),
                assignee == null ? null : assignee.getId(),
                assignee == null ? null : assignee.getFullName(),
                reporter == null ? null : reporter.getId(),
                reporter == null ? null : reporter.getFullName(),
                bug.getEnvironment(),
                bug.getCreatedAt(),
                bug.getUpdatedAt()
        );
    }
}
