package com.defectflow.project;

import com.defectflow.project.MembershipDtos.InviteRequest;
import com.defectflow.project.MembershipDtos.MembershipResponse;
import com.defectflow.security.ForbiddenException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
public class ProjectMembershipController {

    private final ProjectMembershipService membershipService;
    private final com.defectflow.bug.BugService bugService;

    public ProjectMembershipController(
            ProjectMembershipService membershipService,
            com.defectflow.bug.BugService bugService
    ) {
        this.membershipService = membershipService;
        this.bugService = bugService;
    }

    @GetMapping("/api/projects/{projectId}/members")
    public List<MembershipResponse> listMembers(@PathVariable Long projectId) {
        return membershipService.listMembers(projectId).stream()
                .map(MembershipResponse::from)
                .toList();
    }

    @PostMapping("/api/projects/{projectId}/invitations")
    public MembershipResponse invite(@PathVariable Long projectId, @RequestBody InviteRequest request) {
        if (request == null || request.userId() == null) {
            throw new IllegalArgumentException("User is required.");
        }
        return MembershipResponse.from(membershipService.invite(projectId, request.userId()));
    }

    @PostMapping("/api/projects/{projectId}/invitations/{membershipId}/cancel")
    public ResponseEntity<Void> cancel(@PathVariable Long projectId, @PathVariable Long membershipId) {
        membershipService.cancel(membershipId);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/api/projects/{projectId}/members/{userId}")
    public ResponseEntity<Void> remove(@PathVariable Long projectId, @PathVariable Long userId) {
        membershipService.removeMember(projectId, userId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/api/projects/{projectId}/developers")
    public List<com.defectflow.user.UserResponse> developers(@PathVariable Long projectId) {
        return bugService.listAssignableDevelopers(projectId).stream()
                .map(com.defectflow.user.UserResponse::from)
                .toList();
    }

    @GetMapping("/api/invitations")
    public List<MembershipResponse> myInvitations() {
        return membershipService.myInvitations().stream()
                .map(MembershipResponse::from)
                .toList();
    }

    @PostMapping("/api/invitations/{id}/accept")
    public MembershipResponse accept(@PathVariable Long id) {
        return MembershipResponse.from(membershipService.accept(id));
    }

    @PostMapping("/api/invitations/{id}/decline")
    public MembershipResponse decline(@PathVariable Long id) {
        return MembershipResponse.from(membershipService.decline(id));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiError> handleInvalidInput(IllegalArgumentException exception) {
        return ResponseEntity.badRequest().body(new ApiError(exception.getMessage()));
    }

    @ExceptionHandler(ForbiddenException.class)
    public ResponseEntity<ApiError> handleForbidden(ForbiddenException exception) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(new ApiError(exception.getMessage()));
    }
}
