package com.defectflow.project;

public record CreateProjectRequest(
        String code,
        String name,
        String description,
        String status,
        Long ownerId
) {
}
