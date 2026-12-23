package com.defectflow.user;

import java.time.Instant;

public record UserResponse(
        Long id,
        String code,
        String username,
        String fullName,
        String email,
        String role,
        String status,
        Instant createdAt,
        Instant updatedAt
) {

    public static UserResponse from(User user) {
        return new UserResponse(
                user.getId(),
                user.getCode(),
                user.getUsername(),
                user.getFullName(),
                user.getEmail(),
                user.getRole(),
                user.getStatus(),
                user.getCreatedAt(),
                user.getUpdatedAt()
        );
    }
}
