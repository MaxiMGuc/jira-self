package com.defectflow.testrun;

import com.defectflow.bug.BugResponse;
import com.defectflow.testrun.TestRunDtos.CreateBugFromResultRequest;
import com.defectflow.testrun.TestRunDtos.CreateTestRunRequest;
import com.defectflow.testrun.TestRunDtos.TestResultResponse;
import com.defectflow.testrun.TestRunDtos.TestRunResponse;
import com.defectflow.testrun.TestRunDtos.UpdateResultRequest;
import com.defectflow.testrun.TestRunDtos.UpdateRunStatusRequest;
import com.defectflow.testrun.TestRunDtos.UpdateStepResultRequest;
import org.springframework.http.ResponseEntity;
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

@RestController
@RequestMapping("/api/test-runs")
public class TestRunController {

    private final TestRunService testRunService;

    public TestRunController(TestRunService testRunService) {
        this.testRunService = testRunService;
    }

    @GetMapping
    public List<TestRunResponse> findAll(
            @RequestParam(required = false) String projectCode,
            @RequestParam(required = false) String releaseCode
    ) {
        return testRunService.listVisible(projectCode, releaseCode);
    }

    @GetMapping("/{code}")
    public TestRunResponse findByCode(@PathVariable String code) {
        return TestRunResponse.from(testRunService.requireVisible(code));
    }

    @PostMapping
    public ResponseEntity<TestRunResponse> create(@RequestBody CreateTestRunRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Test run is required.");
        }
        TestRun created = testRunService.create(request.name(), request.suiteCode(), request.releaseCode());
        URI location = URI.create("/api/test-runs/" + created.getCode());
        return ResponseEntity.created(location).body(TestRunResponse.from(created));
    }

    @PatchMapping("/{code}/status")
    public TestRunResponse changeStatus(@PathVariable String code, @RequestBody UpdateRunStatusRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Run status is required.");
        }
        return TestRunResponse.from(testRunService.changeStatus(code, request.status()));
    }

    @GetMapping("/{code}/results")
    public List<TestResultResponse> results(@PathVariable String code) {
        return testRunService.requireVisible(code).getResults().stream()
                .map(TestResultResponse::summary)
                .toList();
    }

    @GetMapping("/{code}/results/{resultId}")
    public TestResultResponse result(@PathVariable String code, @PathVariable Long resultId) {
        return TestResultResponse.detail(testRunService.requireVisibleResult(code, resultId));
    }

    @PatchMapping("/{code}/results/{resultId}")
    public TestResultResponse updateResult(
            @PathVariable String code,
            @PathVariable Long resultId,
            @RequestBody UpdateResultRequest request
    ) {
        if (request == null) {
            throw new IllegalArgumentException("Test result is required.");
        }
        return TestResultResponse.detail(testRunService.updateResult(
                code,
                resultId,
                request.status(),
                request.actualResult(),
                request.comment()
        ));
    }

    @PatchMapping("/{code}/results/{resultId}/steps/{stepId}")
    public TestResultResponse updateStep(
            @PathVariable String code,
            @PathVariable Long resultId,
            @PathVariable Long stepId,
            @RequestBody UpdateStepResultRequest request
    ) {
        if (request == null) {
            throw new IllegalArgumentException("Step result is required.");
        }
        testRunService.updateStep(code, resultId, stepId, request.status(), request.actualResult(), request.comment());
        return TestResultResponse.detail(testRunService.requireVisibleResult(code, resultId));
    }

    @PostMapping("/{code}/results/{resultId}/bug")
    public BugResponse createBug(
            @PathVariable String code,
            @PathVariable Long resultId,
            @RequestBody CreateBugFromResultRequest request
    ) {
        return BugResponse.from(testRunService.createBugFromFailure(code, resultId, request));
    }
}
