package com.defectflow.release;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "release_quality_gates")
public class ReleaseQualityGate {

    public static final int DEFAULT_MINIMUM_PASS_RATE_PERCENT = 95;
    public static final int DEFAULT_MAXIMUM_FAILED = 0;
    public static final int DEFAULT_MAXIMUM_BLOCKED = 0;
    public static final int DEFAULT_MAXIMUM_NOT_RUN = 0;
    public static final int DEFAULT_MAXIMUM_IN_PROGRESS_RUNS = 0;
    public static final int DEFAULT_MINIMUM_COMPLETED_RUNS = 1;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "release_id", nullable = false, unique = true)
    private Release release;

    @Column(name = "minimum_pass_rate_percent", nullable = false)
    private int minimumPassRatePercent;

    @Column(name = "maximum_failed", nullable = false)
    private int maximumFailed;

    @Column(name = "maximum_blocked", nullable = false)
    private int maximumBlocked;

    @Column(name = "maximum_not_run", nullable = false)
    private int maximumNotRun;

    @Column(name = "maximum_in_progress_runs", nullable = false)
    private int maximumInProgressRuns;

    @Column(name = "minimum_completed_runs", nullable = false)
    private int minimumCompletedRuns;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public static ReleaseQualityGate defaultsFor(Release release) {
        Instant now = Instant.now();
        ReleaseQualityGate gate = new ReleaseQualityGate();
        gate.setRelease(release);
        gate.setMinimumPassRatePercent(DEFAULT_MINIMUM_PASS_RATE_PERCENT);
        gate.setMaximumFailed(DEFAULT_MAXIMUM_FAILED);
        gate.setMaximumBlocked(DEFAULT_MAXIMUM_BLOCKED);
        gate.setMaximumNotRun(DEFAULT_MAXIMUM_NOT_RUN);
        gate.setMaximumInProgressRuns(DEFAULT_MAXIMUM_IN_PROGRESS_RUNS);
        gate.setMinimumCompletedRuns(DEFAULT_MINIMUM_COMPLETED_RUNS);
        gate.setCreatedAt(now);
        gate.setUpdatedAt(now);
        return gate;
    }

    public Long getId() {
        return id;
    }

    public Release getRelease() {
        return release;
    }

    public void setRelease(Release release) {
        this.release = release;
    }

    public int getMinimumPassRatePercent() {
        return minimumPassRatePercent;
    }

    public void setMinimumPassRatePercent(int minimumPassRatePercent) {
        this.minimumPassRatePercent = minimumPassRatePercent;
    }

    public int getMaximumFailed() {
        return maximumFailed;
    }

    public void setMaximumFailed(int maximumFailed) {
        this.maximumFailed = maximumFailed;
    }

    public int getMaximumBlocked() {
        return maximumBlocked;
    }

    public void setMaximumBlocked(int maximumBlocked) {
        this.maximumBlocked = maximumBlocked;
    }

    public int getMaximumNotRun() {
        return maximumNotRun;
    }

    public void setMaximumNotRun(int maximumNotRun) {
        this.maximumNotRun = maximumNotRun;
    }

    public int getMaximumInProgressRuns() {
        return maximumInProgressRuns;
    }

    public void setMaximumInProgressRuns(int maximumInProgressRuns) {
        this.maximumInProgressRuns = maximumInProgressRuns;
    }

    public int getMinimumCompletedRuns() {
        return minimumCompletedRuns;
    }

    public void setMinimumCompletedRuns(int minimumCompletedRuns) {
        this.minimumCompletedRuns = minimumCompletedRuns;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
