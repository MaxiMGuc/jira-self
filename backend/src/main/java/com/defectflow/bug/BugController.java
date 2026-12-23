package com.defectflow.bug;

import com.defectflow.project.ApiError;
import com.defectflow.project.Project;
import com.defectflow.user.User;
import com.defectflow.user.UserResponse;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.List;

@RestController
@RequestMapping("/api/bugs")
public class BugController {

    private final BugService bugService;

    public BugController(BugService bugService) {
        this.bugService = bugService;
    }

    @GetMapping
    public List<BugResponse> findAll() {
        return bugService.findVisible().stream()
                .map(BugResponse::from)
                .toList();
    }

    @GetMapping("/{code}")
    public ResponseEntity<BugResponse> findByCode(@PathVariable String code) {
        return bugService.findVisibleByCode(code)
                .map(bug -> ResponseEntity.ok(BugResponse.from(bug)))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping("/{code}/history")
    public List<BugHistoryResponse> history(@PathVariable String code) {
        return bugService.findHistory(code).stream()
                .map(BugHistoryResponse::from)
                .toList();
    }

    @PostMapping
    public ResponseEntity<BugResponse> create(@RequestBody CreateBugRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Bug is required.");
        }

        Bug bug = new Bug();
        bug.setCode(request.code());
        bug.setTitle(request.title());
        bug.setDescription(request.description());
        bug.setPriority(request.priority());
        bug.setSeverity(request.severity());
        bug.setEnvironment(request.environment());
        bug.setProject(idOnlyProject(request.projectId()));
        bug.setAssignee(idOnlyUser(request.assigneeId()));

        Bug created = bugService.create(bug);
        URI location = URI.create("/api/bugs/" + created.getCode());
        return ResponseEntity.created(location).body(BugResponse.from(created));
    }

    @PutMapping("/{code}")
    public ResponseEntity<BugResponse> update(
            @PathVariable String code,
            @RequestBody UpdateBugRequest request
    ) {
        if (request == null) {
            throw new IllegalArgumentException("Bug is required.");
        }

        Bug changes = new Bug();
        changes.setTitle(request.title());
        changes.setDescription(request.description());
        changes.setPriority(request.priority());
        changes.setSeverity(request.severity());
        changes.setEnvironment(request.environment());
        changes.setProject(idOnlyProject(request.projectId()));
        changes.setAssignee(idOnlyUser(request.assigneeId()));

        return bugService.update(code, changes)
                .map(bug -> ResponseEntity.ok(BugResponse.from(bug)))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PatchMapping("/{code}/assignee")
    public ResponseEntity<BugResponse> assignDeveloper(
            @PathVariable String code,
            @RequestBody UpdateBugAssigneeRequest request
    ) {
        if (request == null) {
            throw new IllegalArgumentException("Assignee is required.");
        }
        return bugService.assignDeveloper(code, request.assigneeId())
                .map(bug -> ResponseEntity.ok(BugResponse.from(bug)))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PatchMapping("/{code}/status")
    public ResponseEntity<BugResponse> changeStatus(
            @PathVariable String code,
            @RequestBody UpdateBugStatusRequest request
    ) {
        if (request == null) {
            throw new IllegalArgumentException("Bug status is required.");
        }
        return bugService.changeStatus(code, request.status(), request.reason())
                .map(bug -> ResponseEntity.ok(BugResponse.from(bug)))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping("/{code}/comments")
    public List<BugCommentResponse> listComments(@PathVariable String code) {
        return bugService.findComments(code).stream()
                .map(BugCommentResponse::from)
                .toList();
    }

    @PostMapping("/{code}/comments")
    public ResponseEntity<BugCommentResponse> createComment(
            @PathVariable String code,
            @RequestBody CreateBugCommentRequest request
    ) {
        if (request == null) {
            throw new IllegalArgumentException("Comment is required.");
        }
        BugComment created = bugService.addComment(code, request.body());
        URI location = URI.create("/api/bugs/" + created.getBug().getCode() + "/comments");
        return ResponseEntity.created(location).body(BugCommentResponse.from(created));
    }

    @GetMapping("/assignees/{projectId}")
    public List<UserResponse> assignees(@PathVariable Long projectId) {
        return bugService.listAssignableDevelopers(projectId).stream()
                .map(UserResponse::from)
                .toList();
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ApiError> handleNotFound(ResourceNotFoundException exception) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(new ApiError(exception.getMessage()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiError> handleInvalidInput(IllegalArgumentException exception) {
        if ("Bug code already exists.".equals(exception.getMessage())) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(new ApiError(exception.getMessage()));
        }
        return ResponseEntity.badRequest().body(new ApiError(exception.getMessage()));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiError> handleConstraint(DataIntegrityViolationException exception) {
        String detail = String.valueOf(exception.getMostSpecificCause().getMessage()).toLowerCase();
        if (detail.contains("uq_bugs_code")) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(new ApiError("A bug with this code already exists."));
        }
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(new ApiError("The request conflicts with existing data."));
    }

    private static Project idOnlyProject(Long id) {
        if (id == null) {
            return null;
        }
        Project project = new Project();
        project.setId(id);
        return project;
    }

    private static User idOnlyUser(Long id) {
        if (id == null) {
            return null;
        }
        User user = new User();
        user.setId(id);
        return user;
    }
}
