package com.defectflow.project;

public record UpdateProjectRequest(
        String name,
        String description,
        String status,
        Long ownerId
) {
}
