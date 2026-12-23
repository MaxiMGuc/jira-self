package com.defectflow.project;

import com.defectflow.user.User;

import java.time.Instant;

public final class MembershipDtos {

    private MembershipDtos() {
    }

    public record InviteRequest(Long userId) {
    }

    public record MembershipResponse(
            Long id,
            Long projectId,
            String projectCode,
            String projectName,
            Long userId,
            String username,
            String fullName,
            String email,
            String role,
            Long invitedById,
            String invitedByName,
            String status,
            Instant createdAt,
            Instant respondedAt
    ) {
        public static MembershipResponse from(ProjectMembership membership) {
            User user = membership.getUser();
            User invitedBy = membership.getInvitedBy();
            Project project = membership.getProject();
            return new MembershipResponse(
                    membership.getId(),
                    project.getId(),
                    project.getCode(),
                    project.getName(),
                    user.getId(),
                    user.getUsername(),
                    user.getFullName(),
                    user.getEmail(),
                    user.getRole(),
                    invitedBy.getId(),
                    invitedBy.getFullName(),
                    membership.getStatus(),
                    membership.getCreatedAt(),
                    membership.getRespondedAt()
            );
        }
    }
}
