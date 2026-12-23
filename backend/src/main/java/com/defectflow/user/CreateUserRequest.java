package com.defectflow.user;

public record CreateUserRequest(
        String username,
        String fullName,
        String email,
        String password,
        String role
) {
}
