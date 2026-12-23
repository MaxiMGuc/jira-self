package com.defectflow.project;

import com.defectflow.security.ForbiddenException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.List;

@RestController
@RequestMapping("/api/projects")
public class ProjectController {

    private final ProjectService projectService;

    public ProjectController(ProjectService projectService) {
        this.projectService = projectService;
    }

    @GetMapping
    public List<ProjectResponse> findAll() {
        return projectService.findVisible().stream()
                .map(projectService::toResponse)
                .toList();
    }

    @GetMapping("/{id}")
    public ResponseEntity<ProjectResponse> findById(@PathVariable Long id) {
        return projectService.findVisibleById(id)
                .map(project -> ResponseEntity.ok(projectService.toResponse(project)))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PostMapping
    public ResponseEntity<ProjectResponse> create(@RequestBody CreateProjectRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Project is required.");
        }

        Project project = new Project();
        project.setCode(request.code());
        project.setName(request.name());
        project.setDescription(request.description());
        project.setStatus(request.status());

        Project created = projectService.create(project, request.ownerId());
        URI location = URI.create("/api/projects/" + created.getId());
        return ResponseEntity.created(location).body(projectService.toResponse(created));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ProjectResponse> update(
            @PathVariable Long id,
            @RequestBody UpdateProjectRequest request
    ) {
        if (request == null) {
            throw new IllegalArgumentException("Project is required.");
        }

        Project changes = new Project();
        changes.setName(request.name());
        changes.setDescription(request.description());
        changes.setStatus(request.status());

        return projectService.update(id, changes, request.ownerId())
                .map(project -> ResponseEntity.ok(projectService.toResponse(project)))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        if (!projectService.delete(id)) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.noContent().build();
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiError> handleInvalidInput(IllegalArgumentException exception) {
        return ResponseEntity.badRequest().body(new ApiError(exception.getMessage()));
    }

    @ExceptionHandler(ForbiddenException.class)
    public ResponseEntity<ApiError> handleForbidden(ForbiddenException exception) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(new ApiError(exception.getMessage()));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiError> handleConstraint(DataIntegrityViolationException exception) {
        String detail = String.valueOf(exception.getMostSpecificCause().getMessage()).toLowerCase();
        if (detail.contains("fk_bugs_project") || detail.contains("fk_test_cases_project")) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(new ApiError("Project cannot be deleted while related records still exist."));
        }
        if (detail.contains("uq_projects_code")) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(new ApiError("A project with this code already exists."));
        }
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(new ApiError("The request conflicts with existing data."));
    }
}
