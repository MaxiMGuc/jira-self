package com.defectflow.testcase;

import com.defectflow.bug.Bug;
import com.defectflow.project.ApiError;
import com.defectflow.project.Project;
import com.defectflow.user.User;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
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
@RequestMapping("/api/test-cases")
public class TestCaseController {

    private final TestCaseService testCaseService;

    public TestCaseController(TestCaseService testCaseService) {
        this.testCaseService = testCaseService;
    }

    @GetMapping
    public List<TestCaseResponse> findAll() {
        return testCaseService.findAll().stream()
                .map(TestCaseResponse::summary)
                .toList();
    }

    @GetMapping("/{id}")
    public ResponseEntity<TestCaseResponse> findByCode(@PathVariable String id) {
        return testCaseService.findByCode(id)
                .map(testCase -> ResponseEntity.ok(TestCaseResponse.from(testCase)))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PostMapping
    public ResponseEntity<TestCaseResponse> create(@RequestBody CreateTestCaseRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Test case is required.");
        }

        TestCase created = testCaseService.create(toTestCase(request), request.steps());
        URI location = URI.create("/api/test-cases/" + created.getCode());
        return ResponseEntity.created(location).body(TestCaseResponse.from(created));
    }

    @PutMapping("/{id}")
    public ResponseEntity<TestCaseResponse> update(
            @PathVariable String id,
            @RequestBody UpdateTestCaseRequest request
    ) {
        if (request == null) {
            throw new IllegalArgumentException("Test case is required.");
        }

        TestCase changes = new TestCase();
        changes.setTitle(request.title());
        changes.setDescription(request.description());
        changes.setPreconditions(request.preconditions());
        changes.setExpectedResult(request.expectedResult());
        changes.setPriority(request.priority());
        changes.setProject(idOnlyProject(request.projectId()));
        changes.setRelatedBug(idOnlyBug(request.relatedBugId()));

        return testCaseService.update(id, changes, request.steps())
                .map(testCase -> ResponseEntity.ok(TestCaseResponse.from(testCase)))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PatchMapping("/{id}/status")
    public ResponseEntity<TestCaseResponse> changeStatus(
            @PathVariable String id,
            @RequestBody UpdateTestCaseStatusRequest request
    ) {
        if (request == null) {
            throw new IllegalArgumentException("Test case status is required.");
        }
        return testCaseService.changeStatus(id, request.status())
                .map(testCase -> ResponseEntity.ok(TestCaseResponse.from(testCase)))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable String id) {
        if (!testCaseService.delete(id)) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.noContent().build();
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ApiError> handleNotFound(ResourceNotFoundException exception) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(new ApiError(exception.getMessage()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiError> handleInvalidInput(IllegalArgumentException exception) {
        if ("Test case code already exists.".equals(exception.getMessage())) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(new ApiError(exception.getMessage()));
        }
        return ResponseEntity.badRequest().body(new ApiError(exception.getMessage()));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiError> handleConstraint(DataIntegrityViolationException exception) {
        String detail = String.valueOf(exception.getMostSpecificCause().getMessage()).toLowerCase();
        if (detail.contains("uq_test_cases_code")) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(new ApiError("A test case with this code already exists."));
        }
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(new ApiError("The request conflicts with existing data."));
    }

    private static TestCase toTestCase(CreateTestCaseRequest request) {
        TestCase testCase = new TestCase();
        testCase.setCode(request.code());
        testCase.setTitle(request.title());
        testCase.setDescription(request.description());
        testCase.setPreconditions(request.preconditions());
        testCase.setExpectedResult(request.expectedResult());
        testCase.setPriority(request.priority());
        testCase.setProject(idOnlyProject(request.projectId()));
        testCase.setAuthor(idOnlyUser(request.authorId()));
        testCase.setRelatedBug(idOnlyBug(request.relatedBugId()));
        return testCase;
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

    private static Bug idOnlyBug(Long id) {
        if (id == null) {
            return null;
        }
        Bug bug = new Bug();
        bug.setId(id);
        return bug;
    }
}
