package com.defectflow.release;

import com.defectflow.project.Project;
import com.defectflow.project.repository.ProjectRepository;
import com.defectflow.release.ReleaseDtos.ReleaseQualityMetrics;
import com.defectflow.release.ReleaseDtos.ReleaseQualityResponse;
import com.defectflow.release.ReleaseDtos.ReleaseResultStatistics;
import com.defectflow.release.ReleaseDtos.ReleaseRunStatistics;
import com.defectflow.release.repository.ReleaseRepository;
import com.defectflow.testrun.repository.TestResultRepository;
import com.defectflow.testrun.repository.TestRunRepository;
import com.defectflow.security.AccessService;
import com.defectflow.security.ConflictException;
import com.defectflow.security.CurrentUserService;
import com.defectflow.security.NotFoundException;
import com.defectflow.user.User;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
@Transactional
public class ReleaseService {

    private static final String INITIAL_STATUS = "PLANNED";
    private static final long FIRST_CODE_NUMBER = 1;
    private static final int VERSION_MAX_LENGTH = 40;
    private static final int NAME_MAX_LENGTH = 80;
    private static final int DESCRIPTION_MAX_LENGTH = 1000;
    private static final Set<String> STATUSES = Set.of("PLANNED", "IN_PROGRESS", "RELEASED", "CANCELLED");
    private static final Map<String, Set<String>> ALLOWED_TRANSITIONS = Map.of(
            "PLANNED", Set.of("IN_PROGRESS", "CANCELLED"),
            "IN_PROGRESS", Set.of("RELEASED", "CANCELLED"),
            "RELEASED", Set.of(),
            "CANCELLED", Set.of()
    );

    private final ReleaseRepository releaseRepository;
    private final ProjectRepository projectRepository;
    private final TestRunRepository testRunRepository;
    private final TestResultRepository testResultRepository;
    private final QualityGateService qualityGateService;
    private final CurrentUserService currentUserService;
    private final AccessService accessService;
    private final EntityManager entityManager;

    public ReleaseService(
            ReleaseRepository releaseRepository,
            ProjectRepository projectRepository,
            TestRunRepository testRunRepository,
            TestResultRepository testResultRepository,
            QualityGateService qualityGateService,
            CurrentUserService currentUserService,
            AccessService accessService,
            EntityManager entityManager
    ) {
        this.releaseRepository = releaseRepository;
        this.projectRepository = projectRepository;
        this.testRunRepository = testRunRepository;
        this.testResultRepository = testResultRepository;
        this.qualityGateService = qualityGateService;
        this.currentUserService = currentUserService;
        this.accessService = accessService;
        this.entityManager = entityManager;
    }

    public Release create(String version, String name, String description, Long projectId, LocalDate targetDate) {
        User actor = currentUserService.requireUser();
        Project project = requireProject(projectId);
        accessService.requireManageReleases(actor, project);

        String nextVersion = requireVersion(version);
        requireUniqueVersion(project.getId(), nextVersion, null);

        Release release = new Release();
        release.setCode(generateCode());
        release.setVersion(nextVersion);
        release.setName(requireName(name));
        release.setDescription(normalizeDescription(description));
        release.setStatus(INITIAL_STATUS);
        release.setTargetDate(requireTargetDate(targetDate));
        release.setProject(project);
        release.setCreatedBy(actor);
        Release saved = persist(release);
        qualityGateService.ensureDefault(saved);
        return saved;
    }

    @Transactional(readOnly = true)
    public List<Release> findVisible(String projectCode) {
        User actor = currentUserService.requireUser();
        List<Long> projectIds = accessService.visibleProjectIds(actor);
        if (projectCode != null && !projectCode.isBlank()) {
            Project project = projectRepository.findByCode(projectCode.trim())
                    .orElseThrow(() -> new NotFoundException("Project was not found."));
            accessService.requireViewProject(actor, project);
            projectIds = List.of(project.getId());
        }
        if (projectIds.isEmpty()) {
            return List.of();
        }
        return releaseRepository.findByProjectIdIn(projectIds);
    }

    @Transactional(readOnly = true)
    public ReleaseQualityResponse quality(String code) {
        Release release = requireVisible(code);
        Map<String, Long> runCounts = toCountMap(testRunRepository.countStatusesByReleaseId(release.getId()));
        Map<String, Long> resultCounts = toCountMap(
                testResultRepository.countStatusesByReleaseIdExcludingRunStatus(release.getId(), "CANCELLED")
        );

        long inProgressRuns = countOf(runCounts, "IN_PROGRESS");
        long completedRuns = countOf(runCounts, "COMPLETED");
        long cancelledRuns = countOf(runCounts, "CANCELLED");
        long passed = countOf(resultCounts, "PASS");
        long failed = countOf(resultCounts, "FAIL");
        long blocked = countOf(resultCounts, "BLOCKED");
        long skipped = countOf(resultCounts, "SKIPPED");
        long notRun = countOf(resultCounts, "NOT_RUN");
        long inProgressResults = countOf(resultCounts, "IN_PROGRESS");
        long totalExecuted = passed + failed + blocked + skipped;
        long remainingTests = notRun + inProgressResults;
        Long passRatePercent = totalExecuted == 0
                ? null
                : Math.round(passed * 100.0 / totalExecuted);

        return new ReleaseQualityResponse(
                release.getCode(),
                new ReleaseRunStatistics(
                        inProgressRuns + completedRuns + cancelledRuns,
                        inProgressRuns,
                        completedRuns,
                        cancelledRuns
                ),
                new ReleaseResultStatistics(
                        passed + failed + blocked + skipped + notRun + inProgressResults,
                        passed,
                        failed,
                        blocked,
                        skipped,
                        notRun,
                        inProgressResults
                ),
                new ReleaseQualityMetrics(passRatePercent, totalExecuted, remainingTests)
        );
    }

    @Transactional(readOnly = true)
    public ReleaseDtos.QualityGateResponse qualityGate(String code) {
        return qualityGateService.evaluate(requireVisible(code));
    }

    public ReleaseDtos.QualityGateResponse updateQualityGate(
            String code,
            Integer minimumPassRatePercent,
            Integer maximumFailed,
            Integer maximumBlocked,
            Integer maximumNotRun,
            Integer maximumInProgressRuns,
            Integer minimumCompletedRuns
    ) {
        User actor = currentUserService.requireUser();
        Release release = requireVisible(code);
        accessService.requireManageReleases(actor, release.getProject());
        return qualityGateService.update(
                release,
                minimumPassRatePercent,
                maximumFailed,
                maximumBlocked,
                maximumNotRun,
                maximumInProgressRuns,
                minimumCompletedRuns
        );
    }

    public Release requireVisible(String code) {
        User actor = currentUserService.requireUser();
        Release release = releaseRepository.findByCode(requireCode(code))
                .orElseThrow(() -> new NotFoundException("Release was not found."));
        accessService.requireViewProject(actor, release.getProject());
        return release;
    }

    public Release update(String code, String version, String name, String description, LocalDate targetDate) {
        User actor = currentUserService.requireUser();
        Release release = requireVisible(code);
        accessService.requireManageReleases(actor, release.getProject());
        String nextVersion = requireVersion(version);
        requireUniqueVersion(release.getProject().getId(), nextVersion, release.getId());
        release.setVersion(nextVersion);
        release.setName(requireName(name));
        release.setDescription(normalizeDescription(description));
        release.setTargetDate(requireTargetDate(targetDate));
        release.setUpdatedAt(Instant.now());
        return persist(release);
    }

    public Release changeStatus(String code, String status) {
        User actor = currentUserService.requireUser();
        Release release = requireVisible(code);
        accessService.requireManageReleases(actor, release.getProject());
        String nextStatus = requireKnownStatus(status);
        Set<String> allowed = ALLOWED_TRANSITIONS.getOrDefault(release.getStatus(), Set.of());
        if (!allowed.contains(nextStatus)) {
            throw new IllegalArgumentException("This status change is not allowed for the current release state.");
        }
        if ("RELEASED".equals(nextStatus)) {
            qualityGateService.requirePassedForRelease(release);
        }
        release.setStatus(nextStatus);
        if ("RELEASED".equals(nextStatus) && release.getReleasedAt() == null) {
            release.setReleasedAt(Instant.now());
        }
        release.setUpdatedAt(Instant.now());
        return persist(release);
    }

    private Release persist(Release release) {
        Release saved = releaseRepository.save(release);
        releaseRepository.flush();
        entityManager.refresh(saved);
        return releaseRepository.findByCode(saved.getCode()).orElse(saved);
    }

    private void requireUniqueVersion(Long projectId, String version, Long releaseId) {
        boolean duplicate = releaseId == null
                ? releaseRepository.existsSameVersionInProject(projectId, version)
                : releaseRepository.existsSameVersionInProjectExcludingId(projectId, version, releaseId);
        if (duplicate) {
            throw new ConflictException("A release with this version already exists in the project.");
        }
    }

    private Project requireProject(Long projectId) {
        if (projectId == null) {
            throw new IllegalArgumentException("Project is required.");
        }
        return projectRepository.findById(projectId)
                .orElseThrow(() -> new NotFoundException("Project was not found."));
    }

    private String generateCode() {
        long nextNumber = FIRST_CODE_NUMBER;
        String code = "REL-" + nextNumber;
        while (releaseRepository.existsByCode(code)) {
            nextNumber++;
            code = "REL-" + nextNumber;
        }
        return code;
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

    private static String requireCode(String code) {
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("Release code is required.");
        }
        return code.trim();
    }

    private static String requireVersion(String version) {
        String normalized = version == null ? null : version.trim();
        if (normalized == null || normalized.isEmpty()) {
            throw new IllegalArgumentException("Version is required.");
        }
        if (normalized.length() > VERSION_MAX_LENGTH) {
            throw new IllegalArgumentException("Version must be 40 characters or fewer.");
        }
        return normalized;
    }

    private static String requireName(String name) {
        String normalized = name == null ? null : name.trim();
        if (normalized == null || normalized.isEmpty()) {
            throw new IllegalArgumentException("Release name is required.");
        }
        if (normalized.length() > NAME_MAX_LENGTH) {
            throw new IllegalArgumentException("Release name must be 80 characters or fewer.");
        }
        return normalized;
    }

    private static String normalizeDescription(String description) {
        if (description == null) {
            return "";
        }
        if (description.length() > DESCRIPTION_MAX_LENGTH) {
            throw new IllegalArgumentException("Description must be 1000 characters or fewer.");
        }
        return description;
    }

    private static LocalDate requireTargetDate(LocalDate targetDate) {
        if (targetDate == null) {
            throw new IllegalArgumentException("Target date is required.");
        }
        return targetDate;
    }

    private static String requireKnownStatus(String status) {
        if (status == null || status.isBlank()) {
            throw new IllegalArgumentException("Release status is required.");
        }
        String normalized = status.trim().toUpperCase();
        if (!STATUSES.contains(normalized)) {
            throw new IllegalArgumentException("Release status is invalid.");
        }
        return normalized;
    }
}
