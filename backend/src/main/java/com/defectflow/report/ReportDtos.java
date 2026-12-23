package com.defectflow.report;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class ReportDtos {

    private ReportDtos() {
    }

    public record NamedCount(String key, long count) {
    }

    public record TrendPoint(String date, long count) {
    }

    public record ReportProject(String code, String name, String status) {
    }

    public record ReportPeriod(String code, Instant from, Instant to, String bucket) {
    }

    public record ReportSummary(
            long totalBugs,
            long openBugs,
            long totalTestCases,
            long totalTestSuites,
            long totalTestRuns,
            long totalReleases
    ) {
    }

    public record BugReportSection(
            long total,
            long open,
            long unassigned,
            List<NamedCount> byStatus,
            List<NamedCount> byPriority,
            List<NamedCount> bySeverity
    ) {
    }

    public record TestingRunStatistics(
            long totalRuns,
            long inProgressRuns,
            long completedRuns,
            long cancelledRuns
    ) {
    }

    public record TestingResultStatistics(
            long totalResults,
            long passed,
            long failed,
            long blocked,
            long skipped,
            long notRun,
            long inProgress
    ) {
    }

    public record TestingMetrics(
            Long passRatePercent,
            long totalExecuted,
            long remainingTests
    ) {
    }

    public record TestingReportSection(
            TestingRunStatistics runs,
            TestingResultStatistics results,
            TestingMetrics metrics
    ) {
    }

    public record ReleaseReportItem(
            String releaseCode,
            String version,
            String name,
            String status,
            LocalDate targetDate,
            Instant releasedAt,
            String qualityGateStatus,
            Long passRatePercent
    ) {
    }

    public record ReleaseReportSection(
            List<NamedCount> byStatus,
            List<NamedCount> byQualityGate,
            List<ReleaseReportItem> items
    ) {
    }

    public record TrendSection(
            List<TrendPoint> bugsCreated,
            List<TrendPoint> testRunsCreated
    ) {
    }

    public record ProjectReportResponse(
            ReportProject project,
            Instant generatedAt,
            ReportPeriod period,
            ReportSummary summary,
            BugReportSection bugs,
            TestingReportSection testing,
            ReleaseReportSection releases,
            TrendSection trends
    ) {
    }
}
