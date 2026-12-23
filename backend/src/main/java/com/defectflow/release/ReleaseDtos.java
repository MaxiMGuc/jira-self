package com.defectflow.release;

import com.defectflow.project.Project;
import com.defectflow.user.User;

import java.time.Instant;
import java.time.LocalDate;

public final class ReleaseDtos {

    private ReleaseDtos() {
    }

    public record CreateReleaseRequest(
            String version,
            String name,
            String description,
            Long projectId,
            LocalDate targetDate
    ) {
    }

    public record UpdateReleaseRequest(
            String version,
            String name,
            String description,
            LocalDate targetDate
    ) {
    }

    public record UpdateReleaseStatusRequest(String status) {
    }

    public record ReleaseResponse(
            Long id,
            String code,
            String version,
            String name,
            String description,
            String status,
            LocalDate targetDate,
            Instant releasedAt,
            Long projectId,
            String projectCode,
            String projectName,
            Long projectOwnerId,
            String createdByName,
            Instant createdAt,
            Instant updatedAt
    ) {
        public static ReleaseResponse from(Release release) {
            Project project = release.getProject();
            User owner = project == null ? null : project.getOwner();
            User createdBy = release.getCreatedBy();
            return new ReleaseResponse(
                    release.getId(),
                    release.getCode(),
                    release.getVersion(),
                    release.getName(),
                    release.getDescription(),
                    release.getStatus(),
                    release.getTargetDate(),
                    release.getReleasedAt(),
                    project == null ? null : project.getId(),
                    project == null ? null : project.getCode(),
                    project == null ? null : project.getName(),
                    owner == null ? null : owner.getId(),
                    createdBy == null ? null : createdBy.getFullName(),
                    release.getCreatedAt(),
                    release.getUpdatedAt()
            );
        }
    }

    public record ReleaseRunStatistics(
            long totalRuns,
            long inProgressRuns,
            long completedRuns,
            long cancelledRuns
    ) {
    }

    public record ReleaseResultStatistics(
            long totalResults,
            long passed,
            long failed,
            long blocked,
            long skipped,
            long notRun,
            long inProgress
    ) {
    }

    public record ReleaseQualityMetrics(
            Long passRatePercent,
            long totalExecuted,
            long remainingTests
    ) {
    }

    public record ReleaseQualityResponse(
            String releaseCode,
            ReleaseRunStatistics runs,
            ReleaseResultStatistics results,
            ReleaseQualityMetrics metrics
    ) {
    }

    public record UpdateQualityGateRequest(
            Integer minimumPassRatePercent,
            Integer maximumFailed,
            Integer maximumBlocked,
            Integer maximumNotRun,
            Integer maximumInProgressRuns,
            Integer minimumCompletedRuns
    ) {
    }

    public record QualityGateSettings(
            int minimumPassRatePercent,
            int maximumFailed,
            int maximumBlocked,
            int maximumNotRun,
            int maximumInProgressRuns,
            int minimumCompletedRuns
    ) {
        public static QualityGateSettings from(ReleaseQualityGate gate) {
            return new QualityGateSettings(
                    gate.getMinimumPassRatePercent(),
                    gate.getMaximumFailed(),
                    gate.getMaximumBlocked(),
                    gate.getMaximumNotRun(),
                    gate.getMaximumInProgressRuns(),
                    gate.getMinimumCompletedRuns()
            );
        }
    }

    public record QualityGateCriterion(
            String code,
            String name,
            Double actualValue,
            double expectedValue,
            String result
    ) {
    }

    public record QualityGateEvaluation(
            String status,
            String reason,
            Double actualPassRate,
            Long displayedPassRatePercent,
            long failed,
            long blocked,
            long notRun,
            long inProgressRuns,
            long completedRuns,
            long cancelledRuns,
            java.util.List<QualityGateCriterion> criteria
    ) {
    }

    public record QualityGateResponse(
            String releaseCode,
            QualityGateSettings settings,
            QualityGateEvaluation evaluation
    ) {
    }
}
