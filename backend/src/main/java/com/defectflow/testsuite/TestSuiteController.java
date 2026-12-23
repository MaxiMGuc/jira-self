package com.defectflow.testsuite;

import com.defectflow.testsuite.TestSuiteDtos.CreateTestSuiteRequest;
import com.defectflow.testsuite.TestSuiteDtos.TestSuiteResponse;
import com.defectflow.testsuite.TestSuiteDtos.UpdateTestSuiteRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.List;

@RestController
@RequestMapping("/api/test-suites")
public class TestSuiteController {

    private final TestSuiteService testSuiteService;

    public TestSuiteController(TestSuiteService testSuiteService) {
        this.testSuiteService = testSuiteService;
    }

    @GetMapping
    public List<TestSuiteResponse> findAll(@RequestParam(required = false) String projectCode) {
        return testSuiteService.listVisible(projectCode);
    }

    @GetMapping("/{code}")
    public TestSuiteResponse findByCode(@PathVariable String code) {
        return TestSuiteResponse.from(testSuiteService.requireVisible(code));
    }

    @PostMapping
    public ResponseEntity<TestSuiteResponse> create(@RequestBody CreateTestSuiteRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Test suite is required.");
        }
        TestSuite created = testSuiteService.create(
                request.name(),
                request.description(),
                request.projectId(),
                request.testCaseIds()
        );
        URI location = URI.create("/api/test-suites/" + created.getCode());
        return ResponseEntity.created(location).body(TestSuiteResponse.from(created));
    }

    @PutMapping("/{code}")
    public TestSuiteResponse update(@PathVariable String code, @RequestBody UpdateTestSuiteRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Test suite is required.");
        }
        return TestSuiteResponse.from(testSuiteService.update(
                code,
                request.name(),
                request.description(),
                request.testCaseIds()
        ));
    }

    @DeleteMapping("/{code}")
    public ResponseEntity<Void> delete(@PathVariable String code) {
        testSuiteService.delete(code);
        return ResponseEntity.noContent().build();
    }
}
