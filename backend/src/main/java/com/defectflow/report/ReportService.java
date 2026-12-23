package com.defectflow.report;

import com.defectflow.bug.repository.BugRepository;
import com.defectflow.project.Project;
import com.defectflow.project.repository.ProjectRepository;
import com.defectflow.release.QualityGateService;
import com.defectflow.release.Release;
import com.defectflow.release.ReleaseDtos.QualityGateEvaluation;
import com.defectflow.release.ReleaseQualityGate;
import com.defectflow.release.repository.ReleaseQualityGateRepository;
import com.defectflow.release.repository.ReleaseRepository;
import com.defectflow.report.ReportDtos.BugReportSection;
import com.defectflow.report.ReportDtos.NamedCount;
import com.defectflow.report.ReportDtos.ProjectReportResponse;
import com.defectflow.report.ReportDtos.ReleaseReportItem;
import com.defectflow.report.ReportDtos.ReleaseReportSection;
import com.defectflow.report.ReportDtos.ReportPeriod;
import com.defectflow.report.ReportDtos.ReportProject;
import com.defectflow.report.ReportDtos.ReportSummary;
import com.defectflow.report.ReportDtos.TestingMetrics;
import com.defectflow.report.ReportDtos.TestingReportSection;
import com.defectflow.report.ReportDtos.TestingResultStatistics;
import com.defectflow.report.ReportDtos.TestingRunStatistics;
import com.defectflow.report.ReportDtos.TrendPoint;
import com.defectflow.report.ReportDtos.TrendSection;
import com.defectflow.security.AccessService;
import com.defectflow.security.CurrentUserService;
import com.defectflow.security.NotFoundException;
import com.defectflow.testcase.repository.TestCaseRepository;
import com.defectflow.testrun.repository.TestResultRepository;
import com.defectflow.testrun.repository.TestRunRepository;
import com.defectflow.testsuite.repository.TestSuiteRepository;
import com.defectflow.user.User;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@Transactional(readOnly = true)
public class ReportService {

    static final List<String> BUG_STATUSES = List.of(
            "OPEN", "IN_PROGRESS", "FIXED", "READY_FOR_QA", "REOPENED", "VERIFIED", "CLOSED"
    );
    static final List<String> BUG_PRIORITIES = List.of("LOW", "MEDIUM", "HIGH", "CRITICAL");
    static final List<String> BUG_SEVERITIES = List.of("MINOR", "MAJOR", "CRITICAL", "BLOCKER");
    static final List<String> RUN_STATUSES = List.of("IN_PROGRESS", "COMPLETED", "CANCELLED");
    static final List<String> RESULT_STATUSES = List.of("PASS", "FAIL", "BLOCKED", "SKIPPED", "NOT_RUN", "IN_PROGRESS");
    static final List<String> RELEASE_STATUSES = List.of("PLANNED", "IN_PROGRESS", "RELEASED", "CANCELLED");
    static final List<String> GATE_STATUSES = List.of("PASSED", "FAILED", "NOT_EVALUATED");

    private static final String CANCELLED = "CANCELLED";
    private static final String CLOSED = "CLOSED";

    private final CurrentUserService currentUserService;
    private final AccessService accessService;
    private final ProjectRepository projectRepository;
    private final BugRepository bugRepository;
    private final TestCaseRepository testCaseRepository;
    private final TestSuiteRepository testSuiteRepository;
    private final TestRunRepository testRunRepository;
    private final TestResultRepository testResultRepository;
    private final ReleaseRepository releaseRepository;
    private final ReleaseQualityGateRepository gateRepository;
    private final QualityGateService qualityGateService;

    public ReportService(
            CurrentUserService currentUserService,
            AccessService accessService,
            ProjectRepository projectRepository,
            BugRepository bugRepository,
            TestCaseRepository testCaseRepository,
            TestSuiteRepository testSuiteRepository,
            TestRunRepository testRunRepository,
            TestResultRepository testResultRepository,
            ReleaseRepository releaseRepository,
            ReleaseQualityGateRepository gateRepository,
            QualityGateService qualityGateService
    ) {
        this.currentUserService = currentUserService;
        this.accessService = accessService;
        this.projectRepository = projectRepository;
        this.bugRepository = bugRepository;
        this.testCaseRepository = testCaseRepository;
        this.testSuiteRepository = testSuiteRepository;
        this.testRunRepository = testRunRepository;
        this.testResultRepository = testResultRepository;
        this.releaseRepository = releaseRepository;
        this.gateRepository = gateRepository;
        this.qualityGateService = qualityGateService;
    }

    public ProjectReportResponse overview(String projectCode, String periodCode) {
        User actor = currentUserService.requireUser();
        if (projectCode == null || projectCode.isBlank()) {
            throw new IllegalArgumentException("Project code is required.");
        }
        ReportPeriodSpec period = ReportPeriodSpec.parse(periodCode);
        Project project = projectRepository.findByCode(projectCode.trim())
                .orElseThrow(() -> new NotFoundException("Project was not found."));
        accessService.requireViewProject(actor, project);

        Long projectId = project.getId();
        long totalBugs = bugRepository.countByProjectId(projectId);
        long openBugs = bugRepository.countByProjectIdAndStatusNot(projectId, CLOSED);
        long totalTestCases = testCaseRepository.countByProjectId(projectId);
        long totalTestSuites = testSuiteRepository.countByProjectId(projectId);
        long totalTestRuns = testRunRepository.countByProjectId(projectId);
        long totalReleases = releaseRepository.countByProjectId(projectId);

        Map<String, Long> runCounts = toCountMap(testRunRepository.countStatusesByProjectId(projectId));
        Map<String, Long> resultCounts = toCountMap(
                testResultRepository.countStatusesByProjectIdExcludingRunStatus(projectId, CANCELLED)
        );
        long inProgressRuns = countOf(runCounts, "IN_PROGRESS");
        long completedRuns = countOf(runCounts, "COMPLETED");
        long cancelledRuns = countOf(runCounts, CANCELLED);
        long passed = countOf(resultCounts, "PASS");
        long failed = countOf(resultCounts, "FAIL");
        long blocked = countOf(resultCounts, "BLOCKED");
        long skipped = countOf(resultCounts, "SKIPPED");
        long notRun = countOf(resultCounts, "NOT_RUN");
        long inProgressResults = countOf(resultCounts, "IN_PROGRESS");
        long totalExecuted = passed + failed + blocked + skipped;
        Long passRatePercent = totalExecuted == 0 ? null : Math.round(passed * 100.0 / totalExecuted);

        List<Release> releases = releaseRepository.findByProjectIdIn(List.of(projectId));
        Map<Long, ReleaseQualityGate> gatesByReleaseId = new HashMap<>();
        if (!releases.isEmpty()) {
            for (ReleaseQualityGate gate : gateRepository.findByReleaseIdIn(
                    releases.stream().map(Release::getId).toList()
            )) {
                gatesByReleaseId.put(gate.getRelease().getId(), gate);
            }
        }
        Map<Long, Map<String, Long>> runCountsByRelease = nestedCounts(
                testRunRepository.countStatusesByReleaseForProject(projectId)
        );
        Map<Long, Map<String, Long>> resultCountsByRelease = nestedCounts(
                testResultRepository.countStatusesByReleaseForProjectExcludingRunStatus(projectId, CANCELLED)
        );

        List<ReleaseReportItem> releaseItems = new ArrayList<>();
        Map<String, Long> gateStatusCounts = new HashMap<>();
        for (String status : GATE_STATUSES) {
            gateStatusCounts.put(status, 0L);
        }
        for (Release release : releases) {
            ReleaseQualityGate gate = gatesByReleaseId.getOrDefault(
                    release.getId(),
                    ReleaseQualityGate.defaultsFor(release)
            );
            QualityGateEvaluation evaluation = qualityGateService.evaluateFromCounts(
                    gate,
                    runCountsByRelease.getOrDefault(release.getId(), Map.of()),
                    resultCountsByRelease.getOrDefault(release.getId(), Map.of())
            );
            gateStatusCounts.merge(evaluation.status(), 1L, Long::sum);
            releaseItems.add(new ReleaseReportItem(
                    release.getCode(),
                    release.getVersion(),
                    release.getName(),
                    release.getStatus(),
                    release.getTargetDate(),
                    release.getReleasedAt(),
                    evaluation.status(),
                    evaluation.displayedPassRatePercent()
            ));
        }

        Instant generatedAt = Instant.now();
        return new ProjectReportResponse(
                new ReportProject(project.getCode(), project.getName(), project.getStatus()),
                generatedAt,
                new ReportPeriod(period.code(), period.from(), period.to(), period.bucket()),
                new ReportSummary(
                        totalBugs,
                        openBugs,
                        totalTestCases,
                        totalTestSuites,
                        totalTestRuns,
                        totalReleases
                ),
                new BugReportSection(
                        totalBugs,
                        openBugs,
                        bugRepository.countByProjectIdAndAssigneeIsNull(projectId),
                        namedCounts(BUG_STATUSES, toCountMap(bugRepository.countStatusesByProjectId(projectId))),
                        namedCounts(BUG_PRIORITIES, toCountMap(bugRepository.countPrioritiesByProjectId(projectId))),
                        namedCounts(BUG_SEVERITIES, toCountMap(bugRepository.countSeveritiesByProjectId(projectId)))
                ),
                new TestingReportSection(
                        new TestingRunStatistics(
                                inProgressRuns + completedRuns + cancelledRuns,
                                inProgressRuns,
                                completedRuns,
                                cancelledRuns
                        ),
                        new TestingResultStatistics(
                                passed + failed + blocked + skipped + notRun + inProgressResults,
                                passed,
                                failed,
                                blocked,
                                skipped,
                                notRun,
                                inProgressResults
                        ),
                        new TestingMetrics(passRatePercent, totalExecuted, notRun + inProgressResults)
                ),
                new ReleaseReportSection(
                        namedCounts(RELEASE_STATUSES, toCountMap(releaseRepository.countStatusesByProjectId(projectId))),
                        namedCounts(GATE_STATUSES, gateStatusCounts),
                        releaseItems
                ),
                new TrendSection(
                        fillTrend(
                                period,
                                toDayCounts(period.weekly()
                                        ? bugRepository.countCreatedByWeek(projectId, period.from())
                                        : bugRepository.countCreatedByDay(projectId, period.from()))
                        ),
                        fillTrend(
                                period,
                                toDayCounts(period.weekly()
                                        ? testRunRepository.countCreatedByWeek(projectId, period.from())
                                        : testRunRepository.countCreatedByDay(projectId, period.from()))
                        )
                )
        );
    }

    private static List<NamedCount> namedCounts(List<String> keys, Map<String, Long> counts) {
        List<NamedCount> items = new ArrayList<>();
        for (String key : keys) {
            items.add(new NamedCount(key, countOf(counts, key)));
        }
        return items;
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

    private static Map<Long, Map<String, Long>> nestedCounts(List<Object[]> rows) {
        Map<Long, Map<String, Long>> counts = new HashMap<>();
        for (Object[] row : rows) {
            if (row[0] == null || row[1] == null) {
                continue;
            }
            Long releaseId = ((Number) row[0]).longValue();
            counts.computeIfAbsent(releaseId, ignored -> new HashMap<>())
                    .put(String.valueOf(row[1]), ((Number) row[2]).longValue());
        }
        return counts;
    }

    private static Map<LocalDate, Long> toDayCounts(List<Object[]> rows) {
        Map<LocalDate, Long> counts = new HashMap<>();
        for (Object[] row : rows) {
            if (row[0] == null) {
                continue;
            }
            counts.put(toUtcDate(row[0]), ((Number) row[1]).longValue());
        }
        return counts;
    }

    private static LocalDate toUtcDate(Object value) {
        if (value instanceof Instant instant) {
            return instant.atZone(ZoneOffset.UTC).toLocalDate();
        }
        if (value instanceof java.sql.Date date) {
            return date.toLocalDate();
        }
        if (value instanceof java.sql.Timestamp timestamp) {
            return timestamp.toInstant().atZone(ZoneOffset.UTC).toLocalDate();
        }
        if (value instanceof java.time.OffsetDateTime offsetDateTime) {
            return offsetDateTime.toInstant().atZone(ZoneOffset.UTC).toLocalDate();
        }
        if (value instanceof java.time.LocalDateTime localDateTime) {
            return localDateTime.toLocalDate();
        }
        if (value instanceof LocalDate localDate) {
            return localDate;
        }
        throw new IllegalStateException("Unsupported trend date type: " + value.getClass().getName());
    }

    private static List<TrendPoint> fillTrend(ReportPeriodSpec period, Map<LocalDate, Long> counts) {
        List<TrendPoint> points = new ArrayList<>();
        LocalDate cursor = period.firstBucket();
        LocalDate last = period.to().atZone(ZoneOffset.UTC).toLocalDate();
        while (!cursor.isAfter(last)) {
            points.add(new TrendPoint(cursor.toString(), counts.getOrDefault(cursor, 0L)));
            cursor = period.nextBucket(cursor);
        }
        return points;
    }

    private static long countOf(Map<String, Long> counts, String key) {
        return counts.getOrDefault(key, 0L);
    }

    record ReportPeriodSpec(String code, Instant from, Instant to, String bucket, boolean weekly) {

        static ReportPeriodSpec parse(String periodCode) {
            String normalized = periodCode == null ? "30d" : periodCode.trim().toLowerCase();
            Instant to = Instant.now();
            LocalDate today = to.atZone(ZoneOffset.UTC).toLocalDate();
            return switch (normalized) {
                case "7d" -> of("7d", today.minusDays(6), to, false);
                case "30d" -> of("30d", today.minusDays(29), to, false);
                case "90d" -> of("90d", today.minusDays(89), to, true);
                default -> throw new IllegalArgumentException("Period must be 7d, 30d, or 90d.");
            };
        }

        private static ReportPeriodSpec of(String code, LocalDate fromDate, Instant to, boolean weekly) {
            Instant from = fromDate.atStartOfDay(ZoneOffset.UTC).toInstant();
            return new ReportPeriodSpec(code, from, to, weekly ? "WEEK" : "DAY", weekly);
        }

        LocalDate firstBucket() {
            LocalDate start = from.atZone(ZoneOffset.UTC).toLocalDate();
            if (!weekly) {
                return start;
            }
            return start.minusDays(start.getDayOfWeek().getValue() - 1L);
        }

        LocalDate nextBucket(LocalDate current) {
            return weekly ? current.plusWeeks(1) : current.plusDays(1);
        }
    }
}
