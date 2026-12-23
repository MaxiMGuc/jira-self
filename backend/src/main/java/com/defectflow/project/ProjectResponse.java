package com.defectflow.project;

import com.defectflow.user.User;

import java.time.Instant;

public record ProjectResponse(
        Long id,
        String code,
        String name,
        String description,
        String status,
        Long ownerId,
        String ownerName,
        Instant createdAt,
        Instant updatedAt,
        long activeMemberCount,
        long bugCount,
        long testCaseCount
) {

    public static ProjectResponse from(Project project) {
        return from(project, 0, 0, 0);
    }

    public static ProjectResponse from(
            Project project,
            long activeMemberCount,
            long bugCount,
            long testCaseCount
    ) {
        User owner = project.getOwner();
        return new ProjectResponse(
                project.getId(),
                project.getCode(),
                project.getName(),
                project.getDescription(),
                project.getStatus(),
                owner == null ? null : owner.getId(),
                owner == null ? null : owner.getFullName(),
                project.getCreatedAt(),
                project.getUpdatedAt(),
                activeMemberCount,
                bugCount,
                testCaseCount
        );
    }
}
