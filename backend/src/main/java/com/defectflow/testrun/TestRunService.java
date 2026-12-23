package com.defectflow.testrun;

import com.defectflow.bug.Bug;
import com.defectflow.bug.BugService;
import com.defectflow.project.Project;
import com.defectflow.project.repository.ProjectRepository;
import com.defectflow.release.Release;
import com.defectflow.release.repository.ReleaseRepository;
import com.defectflow.security.AccessService;
import com.defectflow.security.ConflictException;
import com.defectflow.security.CurrentUserService;
import com.defectflow.security.NotFoundException;
import com.defectflow.testcase.TestCase;
import com.defectflow.testcase.TestStep;
import com.defectflow.testcase.repository.TestCaseRepository;
import com.defectflow.testrun.repository.TestResultRepository;
import com.defectflow.testrun.repository.TestRunRepository;
import com.defectflow.testsuite.TestSuite;
import com.defectflow.testsuite.TestSuiteCase;
import com.defectflow.testsuite.repository.TestSuiteRepository;
import com.defectflow.testrun.TestRunDtos.CreateBugFromResultRequest;
import com.defectflow.testrun.TestRunDtos.TestRunResponse;
import com.defectflow.user.User;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
@Transactional
public class TestRunService {

    static final Set<String> FINAL_STATUSES = Set.of("PASS", "FAIL", "BLOCKED", "SKIPPED");
    static final Set<String> RESULT_STATUSES = Set.of(
            "NOT_RUN", "IN_PROGRESS", "PASS", "FAIL", "BLOCKED", "SKIPPED"
    );
    static final Set<String> STEP_STATUSES = RESULT_STATUSES;

    private static final long FIRST_CODE_NUMBER = 1001;

    private final TestRunRepository testRunRepository;
    private final TestResultRepository testResultRepository;
    private final TestSuiteRepository testSuiteRepository;
    private final TestCaseRepository testCaseRepository;
    private final ReleaseRepository releaseRepository;
    private final ProjectRepository projectRepository;
    private final CurrentUserService currentUserService;
    private final AccessService accessService;
    private final BugService bugService;

    public TestRunService(
            TestRunRepository testRunRepository,
            TestResultRepository testResultRepository,
            TestSuiteRepository testSuiteRepository,
            TestCaseRepository testCaseRepository,
            ReleaseRepository releaseRepository,
            ProjectRepository projectRepository,
            CurrentUserService currentUserService,
            AccessService accessService,
            BugService bugService
    ) {
        this.testRunRepository = testRunRepository;
        this.testResultRepository = testResultRepository;
        this.testSuiteRepository = testSuiteRepository;
        this.testCaseRepository = testCaseRepository;
        this.releaseRepository = releaseRepository;
        this.projectRepository = projectRepository;
        this.currentUserService = currentUserService;
        this.accessService = accessService;
        this.bugService = bugService;
    }

    public TestRun create(String name, String suiteCode, String releaseCode) {
        User actor = currentUserService.requireUser();
        TestSuite suite = testSuiteRepository.findByCodeWithCases(requireText(suiteCode, "Test suite code is required."))
                .orElseThrow(() -> new NotFoundException("Test suite was not found."));
        Project project = suite.getProject();
        accessService.requireCreateRuns(actor, project);
        if (suite.getCases().isEmpty()) {
            throw new IllegalArgumentException("Add test cases to the suite before creating a run.");
        }
        Release release = resolveAssignableRelease(releaseCode, project);

        TestRun run = new TestRun();
        run.setCode(generateCode());
        run.setName(requireName(name));
        run.setSuite(suite);
        run.setProject(project);
        run.setRelease(release);
        run.setCreatedBy(actor);
        run.setStatus("IN_PROGRESS");

        for (TestSuiteCase membership : suite.getCases()) {
            TestCase source = testCaseRepository.findByIdWithSteps(membership.getTestCase().getId())
                    .orElseThrow(() -> new NotFoundException("Test case was not found."));
            TestResult result = snapshotCase(run, source);
            run.getResults().add(result);
        }
        return persist(run);
    }

    @Transactional(readOnly = true)
    public List<TestRunResponse> listVisible(String projectCode, String releaseCode) {
        List<TestRun> runs = findVisible(projectCode, releaseCode);
        if (runs.isEmpty()) {
            return List.of();
        }
        List<Long> runIds = runs.stream().map(TestRun::getId).toList();
        Map<Long, Map<String, Integer>> countsByRun = new HashMap<>();
        for (Object[] row : testResultRepository.countStatusesByRunIds(runIds)) {
            Long runId = (Long) row[0];
            String status = String.valueOf(row[1]);
            int count = ((Number) row[2]).intValue();
            countsByRun.computeIfAbsent(runId, ignored -> new HashMap<>()).put(status, count);
        }
        return runs.stream()
                .map(run -> TestRunResponse.summary(run, countsByRun.getOrDefault(run.getId(), Map.of())))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<TestRun> findVisible(String projectCode, String releaseCode) {
        User actor = currentUserService.requireUser();
        if (releaseCode != null && !releaseCode.isBlank()) {
            Release release = releaseRepository.findByCode(releaseCode.trim())
                    .orElseThrow(() -> new NotFoundException("Release was not found."));
            accessService.requireViewProject(actor, release.getProject());
            if (projectCode != null && !projectCode.isBlank()
                    && !release.getProject().getCode().equalsIgnoreCase(projectCode.trim())) {
                throw new IllegalArgumentException("The release does not belong to the selected project.");
            }
            return testRunRepository.findByReleaseId(release.getId()).stream()
                    .sorted((left, right) -> Long.compare(right.getId(), left.getId()))
                    .toList();
        }
        List<Long> projectIds = accessService.visibleProjectIds(actor);
        if (projectCode != null && !projectCode.isBlank()) {
            projectIds = List.of(requireVisibleProjectByCode(actor, projectCode).getId());
        }
        if (projectIds.isEmpty()) {
            return List.of();
        }
        return testRunRepository.findByProjectIdIn(projectIds).stream()
                .sorted((left, right) -> Long.compare(right.getId(), left.getId()))
                .toList();
    }

    @Transactional(readOnly = true)
    public TestRun requireVisible(String code) {
        User actor = currentUserService.requireUser();
        TestRun run = testRunRepository.findByCodeWithResults(requireText(code, "Test run code is required."))
                .orElseThrow(() -> new NotFoundException("Test run was not found."));
        accessService.requireViewProject(actor, run.getProject());
        return run;
    }

    public TestRun changeStatus(String code, String requestedStatus) {
        User actor = currentUserService.requireUser();
        TestRun run = requireVisible(code);
        String next = requireText(requestedStatus, "Run status is required.");
        if ("COMPLETED".equals(next)) {
            accessService.requireCompleteRuns(actor, run.getProject());
            requireInProgress(run);
            if (run.getResults().stream().anyMatch(item -> !FINAL_STATUSES.contains(item.getStatus()))) {
                throw new IllegalArgumentException(
                        "A run can be completed only when every test result is PASS, FAIL, BLOCKED, or SKIPPED."
                );
            }
            run.setStatus("COMPLETED");
            run.setCompletedAt(Instant.now());
            return persist(run);
        }
        if ("CANCELLED".equals(next)) {
            accessService.requireCancelRuns(actor, run.getProject());
            requireInProgress(run);
            run.setStatus("CANCELLED");
            run.setCompletedAt(Instant.now());
            return persist(run);
        }
        throw new IllegalArgumentException("Run status must be COMPLETED or CANCELLED.");
    }

    @Transactional(readOnly = true)
    public TestResult requireVisibleResult(String runCode, Long resultId) {
        TestRun run = requireVisible(runCode);
        TestResult result = testResultRepository.findByIdWithSteps(resultId)
                .orElseThrow(() -> new NotFoundException("Test result was not found."));
        if (!result.getRun().getId().equals(run.getId())) {
            throw new NotFoundException("Test result was not found.");
        }
        return result;
    }

    public TestResult updateResult(String runCode, Long resultId, String status, String actualResult, String comment) {
        User actor = currentUserService.requireUser();
        TestResult result = requireVisibleResult(runCode, resultId);
        accessService.requireExecuteTests(actor, result.getRun().getProject());
        requireInProgress(result.getRun());
        String nextStatus = requireAllowed(status, RESULT_STATUSES, "Invalid test result status.");
        validateOverallAgainstSteps(nextStatus, result.getSteps());
        result.setStatus(nextStatus);
        result.setActualResult(limit(actualResult, 2000, "Actual result"));
        result.setComment(limit(comment, 1000, "Comment"));
        markExecuted(result, actor);
        return persistResult(result);
    }

    public TestStepResult updateStep(
            String runCode,
            Long resultId,
            Long stepId,
            String status,
            String actualResult,
            String comment
    ) {
        User actor = currentUserService.requireUser();
        TestResult result = requireVisibleResult(runCode, resultId);
        accessService.requireExecuteTests(actor, result.getRun().getProject());
        requireInProgress(result.getRun());
        TestStepResult step = result.getSteps().stream()
                .filter(item -> item.getId().equals(stepId))
                .findFirst()
                .orElseThrow(() -> new NotFoundException("Step result was not found."));
        step.setStatus(requireAllowed(status, STEP_STATUSES, "Invalid step result status."));
        step.setActualResult(limit(actualResult, 2000, "Actual result"));
        step.setComment(limit(comment, 1000, "Comment"));
        step.setExecutedBy(actor);
        step.setExecutedAt(Instant.now());
        if ("NOT_RUN".equals(result.getStatus())) {
            result.setStatus("IN_PROGRESS");
        }
        if (result.getSteps().stream().anyMatch(item -> "FAIL".equals(item.getStatus()))
                && "PASS".equals(result.getStatus())) {
            result.setStatus("FAIL");
        }
        markExecuted(result, actor);
        persistResult(result);
        return step;
    }

    public Bug createBugFromFailure(String runCode, Long resultId, CreateBugFromResultRequest request) {
        User actor = currentUserService.requireUser();
        TestResult result = requireVisibleResult(runCode, resultId);
        accessService.requireCreateBugFromFailure(actor, result.getRun().getProject());
        if (!"FAIL".equals(result.getStatus())) {
            throw new IllegalArgumentException("A bug can be created only from a FAIL result.");
        }
        if (result.getBug() != null) {
            throw new ConflictException("A bug is already linked to this test result.");
        }
        if (request == null) {
            throw new IllegalArgumentException("Bug is required.");
        }
        Bug bug = new Bug();
        bug.setTitle(request.title());
        bug.setDescription(request.description());
        bug.setPriority(request.priority());
        bug.setSeverity(request.severity());
        bug.setEnvironment(request.environment());
        Project project = new Project();
        project.setId(result.getRun().getProject().getId());
        bug.setProject(project);
        Bug created = bugService.create(bug);
        result.setBug(created);
        persistResult(result);
        return created;
    }

    private TestResult snapshotCase(TestRun run, TestCase source) {
        TestResult result = new TestResult();
        result.setRun(run);
        result.setTestCase(source);
        result.setCaseCode(source.getCode());
        result.setCaseTitle(source.getTitle());
        result.setPreconditions(nullToEmpty(source.getPreconditions()));
        result.setExpectedResult(nullToEmpty(source.getExpectedResult()));
        result.setStatus("NOT_RUN");
        result.setActualResult("");
        result.setComment("");
        for (TestStep step : source.getSteps()) {
            TestStepResult stepResult = new TestStepResult();
            stepResult.setResult(result);
            stepResult.setStepNumber(step.getStepNumber());
            stepResult.setAction(step.getAction());
            stepResult.setExpectedResult(nullToEmpty(step.getExpectedResult()));
            stepResult.setStatus("NOT_RUN");
            stepResult.setActualResult("");
            stepResult.setComment("");
            result.getSteps().add(stepResult);
        }
        return result;
    }

    /**
     * Overall PASS is allowed only when no snapshotted step is FAIL or BLOCKED.
     * A FAIL overall is always allowed so QA can fail a case from comments/actual result.
     * BLOCKED and SKIPPED are tester decisions and do not require matching step statuses.
     */
    private void validateOverallAgainstSteps(String overall, List<TestStepResult> steps) {
        if (!"PASS".equals(overall) || steps.isEmpty()) {
            return;
        }
        boolean blocking = steps.stream()
                .anyMatch(step -> "FAIL".equals(step.getStatus()) || "BLOCKED".equals(step.getStatus()));
        if (blocking) {
            throw new IllegalArgumentException(
                    "Overall result cannot be PASS while a step is FAIL or BLOCKED."
            );
        }
    }

    private void markExecuted(TestResult result, User actor) {
        result.setExecutedBy(actor);
        result.setExecutedAt(Instant.now());
    }

    private TestRun persist(TestRun run) {
        TestRun saved = testRunRepository.save(run);
        testRunRepository.flush();
        return testRunRepository.findByCodeWithResults(saved.getCode()).orElse(saved);
    }

    private TestResult persistResult(TestResult result) {
        TestResult saved = testResultRepository.save(result);
        testResultRepository.flush();
        return testResultRepository.findByIdWithSteps(saved.getId()).orElse(saved);
    }

    private Release resolveAssignableRelease(String releaseCode, Project suiteProject) {
        if (releaseCode == null || releaseCode.isBlank()) {
            return null;
        }
        Release release = releaseRepository.findByCode(releaseCode.trim())
                .orElseThrow(() -> new NotFoundException("Release was not found."));
        if (!release.getProject().getId().equals(suiteProject.getId())) {
            throw new IllegalArgumentException("The release and test suite must belong to the same project.");
        }
        if ("RELEASED".equals(release.getStatus()) || "CANCELLED".equals(release.getStatus())) {
            throw new IllegalArgumentException("Test runs cannot be added to a released or cancelled release.");
        }
        return release;
    }

    private Project requireVisibleProjectByCode(User actor, String projectCode) {
        Project project = projectRepository.findByCode(projectCode.trim())
                .orElseThrow(() -> new NotFoundException("Project was not found."));
        accessService.requireViewProject(actor, project);
        return project;
    }

    private String generateCode() {
        long nextNumber = FIRST_CODE_NUMBER;
        String code = "TR-" + nextNumber;
        while (testRunRepository.existsByCode(code)) {
            nextNumber++;
            code = "TR-" + nextNumber;
        }
        return code;
    }

    private static void requireInProgress(TestRun run) {
        if (!"IN_PROGRESS".equals(run.getStatus())) {
            throw new IllegalArgumentException("Results can be changed only while the run is in progress.");
        }
    }

    private static String requireName(String name) {
        String normalized = name == null ? null : name.trim();
        if (normalized == null || normalized.isEmpty()) {
            throw new IllegalArgumentException("Test run name is required.");
        }
        if (normalized.length() > 80) {
            throw new IllegalArgumentException("Test run name must be 80 characters or fewer.");
        }
        return normalized;
    }

    private static String requireText(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(message);
        }
        return value.trim();
    }

    private static String requireAllowed(String value, Set<String> allowed, String message) {
        String normalized = requireText(value, message);
        if (!allowed.contains(normalized)) {
            throw new IllegalArgumentException(message);
        }
        return normalized;
    }

    private static String limit(String value, int max, String field) {
        String text = value == null ? "" : value;
        if (text.length() > max) {
            throw new IllegalArgumentException(field + " must be " + max + " characters or fewer.");
        }
        return text;
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
