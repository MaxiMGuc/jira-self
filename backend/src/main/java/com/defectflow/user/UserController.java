package com.defectflow.user;

import com.defectflow.project.ApiError;
import com.defectflow.project.MembershipDtos.MembershipResponse;
import com.defectflow.project.ProjectMembershipService;
import com.defectflow.security.AccessService;
import com.defectflow.security.CurrentUserService;
import com.defectflow.security.ForbiddenException;
import com.defectflow.security.NotFoundException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.List;
import java.util.Set;

@RestController
@RequestMapping("/api/users")
public class UserController {

    private static final Set<String> CONFLICT_MESSAGES = Set.of(
            "A user with this username already exists.",
            "A user with this email already exists.",
            "A user with this code already exists."
    );

    private final UserService userService;
    private final ProjectMembershipService membershipService;
    private final CurrentUserService currentUserService;
    private final AccessService accessService;

    public UserController(
            UserService userService,
            ProjectMembershipService membershipService,
            CurrentUserService currentUserService,
            AccessService accessService
    ) {
        this.userService = userService;
        this.membershipService = membershipService;
        this.currentUserService = currentUserService;
        this.accessService = accessService;
    }

    @GetMapping
    public List<UserResponse> findAll() {
        User actor = currentUserService.requireUser();
        accessService.requireAdmin(actor);
        return userService.findAll().stream()
                .map(UserResponse::from)
                .toList();
    }

    @GetMapping("/search")
    public List<UserResponse> search(@RequestParam("q") String query) {
        User actor = currentUserService.requireUser();
        if (accessService.isAdmin(actor)) {
            return userService.searchDirectory(query).stream().map(UserResponse::from).toList();
        }
        if (accessService.isProjectManager(actor)) {
            return userService.searchInvitees(query).stream().map(UserResponse::from).toList();
        }
        throw new ForbiddenException("You cannot search the user directory.");
    }

    @GetMapping("/{id}/memberships")
    public List<MembershipResponse> memberships(@PathVariable Long id) {
        User actor = currentUserService.requireUser();
        accessService.requireAdmin(actor);
        if (userService.findById(id).isEmpty()) {
            throw new NotFoundException("User was not found.");
        }
        return membershipService.listForUser(id).stream()
                .map(MembershipResponse::from)
                .toList();
    }

    @GetMapping("/{id}")
    public ResponseEntity<UserResponse> findById(@PathVariable Long id) {
        User actor = currentUserService.requireUser();
        if (!accessService.isAdmin(actor) && !actor.getId().equals(id)) {
            throw new ForbiddenException("You cannot view this user.");
        }
        return userService.findById(id)
                .map(user -> ResponseEntity.ok(UserResponse.from(user)))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PostMapping
    public ResponseEntity<UserResponse> create(@RequestBody CreateUserRequest request) {
        User actor = currentUserService.requireUser();
        accessService.requireAdmin(actor);
        if (request == null) {
            throw new IllegalArgumentException("User is required.");
        }

        User user = new User();
        user.setUsername(request.username());
        user.setFullName(request.fullName());
        user.setEmail(request.email());
        user.setRole(request.role());

        User created = userService.create(user, request.password());
        URI location = URI.create("/api/users/" + created.getId());
        return ResponseEntity.created(location).body(UserResponse.from(created));
    }

    @PatchMapping("/{id}/role")
    public ResponseEntity<UserResponse> changeRole(
            @PathVariable Long id,
            @RequestBody ChangeUserRoleRequest request
    ) {
        User actor = currentUserService.requireUser();
        accessService.requireAdmin(actor);
        if (request == null) {
            throw new IllegalArgumentException("Role is required.");
        }
        return userService.changeRole(id, request.role(), actor)
                .map(user -> ResponseEntity.ok(UserResponse.from(user)))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PatchMapping("/{id}/status")
    public ResponseEntity<UserResponse> changeStatus(
            @PathVariable Long id,
            @RequestBody ChangeUserStatusRequest request
    ) {
        User actor = currentUserService.requireUser();
        accessService.requireAdmin(actor);
        if (request == null) {
            throw new IllegalArgumentException("Status is required.");
        }
        return userService.changeStatus(id, request.status(), actor)
                .map(user -> ResponseEntity.ok(UserResponse.from(user)))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiError> handleInvalidInput(IllegalArgumentException exception) {
        if (CONFLICT_MESSAGES.contains(exception.getMessage())) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(new ApiError(exception.getMessage()));
        }
        return ResponseEntity.badRequest().body(new ApiError(exception.getMessage()));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiError> handleConstraint(DataIntegrityViolationException exception) {
        String detail = String.valueOf(exception.getMostSpecificCause().getMessage()).toLowerCase();
        if (detail.contains("uq_users_username_lower")) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(new ApiError("A user with this username already exists."));
        }
        if (detail.contains("uq_users_email_lower")) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(new ApiError("A user with this email already exists."));
        }
        if (detail.contains("uq_users_code")) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(new ApiError("A user with this code already exists."));
        }
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(new ApiError("The request conflicts with existing data."));
    }
}
