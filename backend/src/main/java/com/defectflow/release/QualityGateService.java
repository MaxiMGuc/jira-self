package com.defectflow.release;

import com.defectflow.release.ReleaseDtos.QualityGateCriterion;
import com.defectflow.release.ReleaseDtos.QualityGateEvaluation;
import com.defectflow.release.ReleaseDtos.QualityGateResponse;
import com.defectflow.release.ReleaseDtos.QualityGateSettings;
import com.defectflow.release.repository.ReleaseQualityGateRepository;
import com.defectflow.security.ConflictException;
import com.defectflow.testrun.repository.TestResultRepository;
import com.defectflow.testrun.repository.TestRunRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class QualityGateService {

    static final String STATUS_PASSED = "PASSED";
    static final String STATUS_FAILED = "FAILED";
    static final String STATUS_NOT_EVALUATED = "NOT_EVALUATED";
    static final String CRITERION_PASSED = "PASSED";
    static final String CRITERION_FAILED = "FAILED";

    private static final String CANCELLED = "CANCELLED";
    private static final String BLOCKED_RELEASE_MESSAGE =
            "This release cannot be marked released because the quality gate did not pass.";

    private final ReleaseQualityGateRepository gateRepository;
    private final TestRunRepository testRunRepository;
    private final TestResultRepository testResultRepository;

    public QualityGateService(
            ReleaseQualityGateRepository gateRepository,
            TestRunRepository testRunRepository,
            TestResultRepository testResultRepository
    ) {
        this.gateRepository = gateRepository;
        this.testRunRepository = testRunRepository;
        this.testResultRepository = testResultRepository;
    }

    @Transactional
    public ReleaseQualityGate ensureDefault(Release release) {
        return gateRepository.findByReleaseId(release.getId())
                .orElseGet(() -> gateRepository.save(ReleaseQualityGate.defaultsFor(release)));
    }

    @Transactional
    public QualityGateResponse evaluate(Release release) {
        ReleaseQualityGate gate = ensureDefault(release);
        return toResponse(release, gate, evaluate(release.getId(), gate));
    }

    @Transactional
    public QualityGateResponse update(
            Release release,
            Integer minimumPassRatePercent,
            Integer maximumFailed,
            Integer maximumBlocked,
            Integer maximumNotRun,
            Integer maximumInProgressRuns,
            Integer minimumCompletedRuns
    ) {
        ReleaseQualityGate gate = ensureDefault(release);
        gate.setMinimumPassRatePercent(requirePassRate(minimumPassRatePercent));
        gate.setMaximumFailed(requireNonNegative("Maximum failed", maximumFailed));
        gate.setMaximumBlocked(requireNonNegative("Maximum blocked", maximumBlocked));
        gate.setMaximumNotRun(requireNonNegative("Maximum not run", maximumNotRun));
        gate.setMaximumInProgressRuns(requireNonNegative("Maximum in-progress runs", maximumInProgressRuns));
        gate.setMinimumCompletedRuns(requireNonNegative("Minimum completed runs", minimumCompletedRuns));
        gate.setUpdatedAt(Instant.now());
        gateRepository.save(gate);
        gateRepository.flush();
        return toResponse(release, gate, evaluate(release.getId(), gate));
    }

    @Transactional(readOnly = true)
    public void requirePassedForRelease(Release release) {
        ReleaseQualityGate gate = gateRepository.findByReleaseId(release.getId())
                .orElseGet(() -> ReleaseQualityGate.defaultsFor(release));
        QualityGateEvaluation evaluation = evaluate(release.getId(), gate);
        if (STATUS_PASSED.equals(evaluation.status())) {
            return;
        }
        List<String> details = new ArrayList<>();
        if (evaluation.reason() != null && !evaluation.reason().isBlank()) {
            details.add(evaluation.reason());
        }
        for (QualityGateCriterion criterion : evaluation.criteria()) {
            if (CRITERION_FAILED.equals(criterion.result())) {
                details.add(describeFailure(criterion));
            }
        }
        throw new ConflictException(BLOCKED_RELEASE_MESSAGE, details);
    }

    QualityGateEvaluation evaluate(Long releaseId, ReleaseQualityGate gate) {
        Map<String, Long> runCounts = toCountMap(testRunRepository.countStatusesByReleaseId(releaseId));
        Map<String, Long> resultCounts = toCountMap(
                testResultRepository.countStatusesByReleaseIdExcludingRunStatus(releaseId, CANCELLED)
        );
        return evaluateFromCounts(gate, runCounts, resultCounts);
    }

    public QualityGateEvaluation evaluateFromCounts(
            ReleaseQualityGate gate,
            Map<String, Long> runCounts,
            Map<String, Long> resultCounts
    ) {
        long inProgressRuns = countOf(runCounts, "IN_PROGRESS");
        long completedRuns = countOf(runCounts, "COMPLETED");
        long cancelledRuns = countOf(runCounts, CANCELLED);
        long passed = countOf(resultCounts, "PASS");
        long failed = countOf(resultCounts, "FAIL");
        long blocked = countOf(resultCounts, "BLOCKED");
        long skipped = countOf(resultCounts, "SKIPPED");
        long notRun = countOf(resultCounts, "NOT_RUN");
        long totalExecuted = passed + failed + blocked + skipped;
        Double actualPassRate = totalExecuted == 0 ? null : (passed * 100.0 / totalExecuted);
        Long displayedPassRatePercent = actualPassRate == null ? null : Math.round(actualPassRate);

        List<QualityGateCriterion> criteria = List.of(
                criterion(
                        "MINIMUM_PASS_RATE",
                        "Minimum pass rate",
                        actualPassRate,
                        gate.getMinimumPassRatePercent(),
                        actualPassRate != null && actualPassRate >= gate.getMinimumPassRatePercent()
                ),
                criterion(
                        "MAXIMUM_FAILED",
                        "Maximum failed",
                        (double) failed,
                        gate.getMaximumFailed(),
                        failed <= gate.getMaximumFailed()
                ),
                criterion(
                        "MAXIMUM_BLOCKED",
                        "Maximum blocked",
                        (double) blocked,
                        gate.getMaximumBlocked(),
                        blocked <= gate.getMaximumBlocked()
                ),
                criterion(
                        "MAXIMUM_NOT_RUN",
                        "Maximum not run",
                        (double) notRun,
                        gate.getMaximumNotRun(),
                        notRun <= gate.getMaximumNotRun()
                ),
                criterion(
                        "MAXIMUM_IN_PROGRESS_RUNS",
                        "Maximum in-progress runs",
                        (double) inProgressRuns,
                        gate.getMaximumInProgressRuns(),
                        inProgressRuns <= gate.getMaximumInProgressRuns()
                ),
                criterion(
                        "MINIMUM_COMPLETED_RUNS",
                        "Minimum completed runs",
                        (double) completedRuns,
                        gate.getMinimumCompletedRuns(),
                        completedRuns >= gate.getMinimumCompletedRuns()
                )
        );

        String status;
        String reason;
        if (completedRuns == 0 || totalExecuted == 0) {
            status = STATUS_NOT_EVALUATED;
            reason = completedRuns == 0
                    ? "The quality gate needs at least one completed test run."
                    : "Pass rate cannot be evaluated because no tests have been executed.";
        } else if (criteria.stream().allMatch(item -> CRITERION_PASSED.equals(item.result()))) {
            status = STATUS_PASSED;
            reason = "All quality gate criteria passed.";
        } else {
            status = STATUS_FAILED;
            reason = "One or more quality gate criteria failed.";
        }

        return new QualityGateEvaluation(
                status,
                reason,
                actualPassRate,
                displayedPassRatePercent,
                failed,
                blocked,
                notRun,
                inProgressRuns,
                completedRuns,
                cancelledRuns,
                criteria
        );
    }

    private static QualityGateResponse toResponse(
            Release release,
            ReleaseQualityGate gate,
            QualityGateEvaluation evaluation
    ) {
        return new QualityGateResponse(release.getCode(), QualityGateSettings.from(gate), evaluation);
    }

    private static QualityGateCriterion criterion(
            String code,
            String name,
            Double actualValue,
            double expectedValue,
            boolean passed
    ) {
        return new QualityGateCriterion(
                code,
                name,
                actualValue,
                expectedValue,
                passed ? CRITERION_PASSED : CRITERION_FAILED
        );
    }

    private static String describeFailure(QualityGateCriterion criterion) {
        String actual = criterion.actualValue() == null ? "none" : formatNumber(criterion.actualValue());
        if ("MINIMUM_PASS_RATE".equals(criterion.code()) || "MINIMUM_COMPLETED_RUNS".equals(criterion.code())) {
            return criterion.name() + " " + actual + " is below the required " + formatNumber(criterion.expectedValue()) + ".";
        }
        return criterion.name() + " " + actual + " exceeds the maximum of " + formatNumber(criterion.expectedValue()) + ".";
    }

    private static String formatNumber(double value) {
        if (value == Math.rint(value) && !Double.isInfinite(value)) {
            return String.valueOf((long) value);
        }
        return String.format(java.util.Locale.ROOT, "%.4f", value).replaceAll("0+$", "").replaceAll("\\.$", "");
    }

    private static Map<String, Long> toCountMap(List<Object[]> rows) {
        Map<String, Long> counts = new HashMap<>();
        for (Object[] row : rows) {
            if (row[0] == null) {
                continue;
            }
            counts.put(String.valueOf(row[0]), ((Number) row[1]).longValue());
        }
        return counts;
    }

    private static long countOf(Map<String, Long> counts, String status) {
        return counts.getOrDefault(status, 0L);
    }

    private static int requirePassRate(Integer value) {
        int normalized = requireInteger("Minimum pass rate", value);
        if (normalized < 0 || normalized > 100) {
            throw new IllegalArgumentException("Minimum pass rate must be between 0 and 100.");
        }
        return normalized;
    }

    private static int requireNonNegative(String label, Integer value) {
        int normalized = requireInteger(label, value);
        if (normalized < 0) {
            throw new IllegalArgumentException(label + " cannot be negative.");
        }
        return normalized;
    }

    private static int requireInteger(String label, Integer value) {
        if (value == null) {
            throw new IllegalArgumentException(label + " is required.");
        }
        return value;
    }
}
