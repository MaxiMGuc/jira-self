package com.defectflow.testrun;

import com.defectflow.release.Release;

import java.time.Instant;
import java.util.List;
import java.util.Map;

public final class TestRunDtos {

    private TestRunDtos() {
    }

    public record CreateTestRunRequest(String name, String suiteCode, String releaseCode) {
    }

    public record UpdateRunStatusRequest(String status) {
    }

    public record UpdateResultRequest(String status, String actualResult, String comment) {
    }

    public record UpdateStepResultRequest(String status, String actualResult, String comment) {
    }

    public record CreateBugFromResultRequest(
            String title,
            String description,
            String priority,
            String severity,
            String environment
    ) {
    }

    public record StepResultResponse(
            Long id,
            int stepNumber,
            String action,
            String expectedResult,
            String status,
            String actualResult,
            String comment,
            String executedByName,
            Instant executedAt
    ) {
        public static StepResultResponse from(TestStepResult step) {
            return new StepResultResponse(
                    step.getId(),
                    step.getStepNumber(),
                    step.getAction(),
                    step.getExpectedResult(),
                    step.getStatus(),
                    step.getActualResult(),
                    step.getComment(),
                    step.getExecutedBy() == null ? null : step.getExecutedBy().getFullName(),
                    step.getExecutedAt()
            );
        }
    }

    public record TestResultResponse(
            Long id,
            String caseCode,
            String caseTitle,
            String preconditions,
            String expectedResult,
            String status,
            String actualResult,
            String comment,
            String executedByName,
            Instant executedAt,
            String bugCode,
            int stepCount,
            List<StepResultResponse> steps
    ) {
        public static TestResultResponse summary(TestResult result) {
            return from(result, false);
        }

        public static TestResultResponse detail(TestResult result) {
            return from(result, true);
        }

        private static TestResultResponse from(TestResult result, boolean includeSteps) {
            List<StepResultResponse> steps = includeSteps
                    ? result.getSteps().stream().map(StepResultResponse::from).toList()
                    : List.of();
            int stepCount = result.getSteps().size();
            return new TestResultResponse(
                    result.getId(),
                    result.getCaseCode(),
                    result.getCaseTitle(),
                    result.getPreconditions(),
                    result.getExpectedResult(),
                    result.getStatus(),
                    result.getActualResult(),
                    result.getComment(),
                    result.getExecutedBy() == null ? null : result.getExecutedBy().getFullName(),
                    result.getExecutedAt(),
                    result.getBug() == null ? null : result.getBug().getCode(),
                    stepCount,
                    steps
            );
        }
    }

    public record TestRunResponse(
            Long id,
            String code,
            String name,
            String status,
            Long projectId,
            String projectCode,
            String projectName,
            String suiteCode,
            String suiteName,
            String releaseCode,
            String releaseVersion,
            String releaseName,
            String createdByName,
            Instant createdAt,
            Instant startedAt,
            Instant completedAt,
            int totalCount,
            int passCount,
            int failCount,
            int blockedCount,
            int skippedCount,
            int notRunCount,
            int inProgressCount,
            List<TestResultResponse> results
    ) {
        public static TestRunResponse from(TestRun run) {
            List<TestResult> results = run.getResults();
            return listItem(
                    run,
                    results.size(),
                    count(results, "PASS"),
                    count(results, "FAIL"),
                    count(results, "BLOCKED"),
                    count(results, "SKIPPED"),
                    count(results, "NOT_RUN"),
                    count(results, "IN_PROGRESS"),
                    results.stream().map(TestResultResponse::summary).toList()
            );
        }

        public static TestRunResponse summary(TestRun run, Map<String, Integer> statusCounts) {
            int pass = statusCounts.getOrDefault("PASS", 0);
            int fail = statusCounts.getOrDefault("FAIL", 0);
            int blocked = statusCounts.getOrDefault("BLOCKED", 0);
            int skipped = statusCounts.getOrDefault("SKIPPED", 0);
            int notRun = statusCounts.getOrDefault("NOT_RUN", 0);
            int inProgress = statusCounts.getOrDefault("IN_PROGRESS", 0);
            return listItem(
                    run,
                    pass + fail + blocked + skipped + notRun + inProgress,
                    pass,
                    fail,
                    blocked,
                    skipped,
                    notRun,
                    inProgress,
                    List.of()
            );
        }

        private static TestRunResponse listItem(
                TestRun run,
                int totalCount,
                int passCount,
                int failCount,
                int blockedCount,
                int skippedCount,
                int notRunCount,
                int inProgressCount,
                List<TestResultResponse> results
        ) {
            Release release = run.getRelease();
            return new TestRunResponse(
                    run.getId(),
                    run.getCode(),
                    run.getName(),
                    run.getStatus(),
                    run.getProject().getId(),
                    run.getProject().getCode(),
                    run.getProject().getName(),
                    run.getSuite().getCode(),
                    run.getSuite().getName(),
                    release == null ? null : release.getCode(),
                    release == null ? null : release.getVersion(),
                    release == null ? null : release.getName(),
                    run.getCreatedBy().getFullName(),
                    run.getCreatedAt(),
                    run.getStartedAt(),
                    run.getCompletedAt(),
                    totalCount,
                    passCount,
                    failCount,
                    blockedCount,
                    skippedCount,
                    notRunCount,
                    inProgressCount,
                    results
            );
        }

        private static int count(List<TestResult> results, String status) {
            return (int) results.stream().filter(item -> status.equals(item.getStatus())).count();
        }
    }
}
