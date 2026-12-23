package com.defectflow.auth;

import com.defectflow.user.User;

public final class AuthDtos {

    private AuthDtos() {
    }

    public record RegisterRequest(
            String fullName,
            String username,
            String email,
            String password,
            String confirmPassword,
            String role
    ) {
    }

    public record LoginRequest(String identifier, String password) {
    }

    public record AuthUserResponse(
            Long id,
            String code,
            String username,
            String fullName,
            String email,
            String role,
            String status
    ) {
        public static AuthUserResponse from(User user) {
            return new AuthUserResponse(
                    user.getId(),
                    user.getCode(),
                    user.getUsername(),
                    user.getFullName(),
                    user.getEmail(),
                    user.getRole(),
                    user.getStatus()
            );
        }
    }
}
