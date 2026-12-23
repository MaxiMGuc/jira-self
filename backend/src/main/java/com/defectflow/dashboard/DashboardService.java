package com.defectflow.dashboard;

import com.defectflow.bug.Bug;
import com.defectflow.bug.BugHistory;
import com.defectflow.bug.repository.BugHistoryRepository;
import com.defectflow.bug.repository.BugRepository;
import com.defectflow.project.Project;
import com.defectflow.project.repository.ProjectMembershipRepository;
import com.defectflow.project.repository.ProjectRepository;
import com.defectflow.security.AccessService;
import com.defectflow.security.CurrentUserService;
import com.defectflow.testcase.repository.TestCaseRepository;
import com.defectflow.testrun.TestRun;
import com.defectflow.testrun.repository.TestResultRepository;
import com.defectflow.testrun.repository.TestRunRepository;
import com.defectflow.testsuite.repository.TestSuiteRepository;
import com.defectflow.user.User;
import com.defectflow.user.repository.UserRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@Transactional(readOnly = true)
public class DashboardService {

    private static final int RECENT_ACTIVITY_LIMIT = 8;

    private final CurrentUserService currentUserService;
    private final AccessService accessService;
    private final ProjectRepository projectRepository;
    private final ProjectMembershipRepository membershipRepository;
    private final BugRepository bugRepository;
    private final BugHistoryRepository bugHistoryRepository;
    private final UserRepository userRepository;
    private final TestCaseRepository testCaseRepository;
    private final TestSuiteRepository testSuiteRepository;
    private final TestRunRepository testRunRepository;
    private final TestResultRepository testResultRepository;

    public DashboardService(
            CurrentUserService currentUserService,
            AccessService accessService,
            ProjectRepository projectRepository,
            ProjectMembershipRepository membershipRepository,
            BugRepository bugRepository,
            BugHistoryRepository bugHistoryRepository,
            UserRepository userRepository,
            TestCaseRepository testCaseRepository,
            TestSuiteRepository testSuiteRepository,
            TestRunRepository testRunRepository,
            TestResultRepository testResultRepository
    ) {
        this.currentUserService = currentUserService;
        this.accessService = accessService;
        this.projectRepository = projectRepository;
        this.membershipRepository = membershipRepository;
        this.bugRepository = bugRepository;
        this.bugHistoryRepository = bugHistoryRepository;
        this.userRepository = userRepository;
        this.testCaseRepository = testCaseRepository;
        this.testSuiteRepository = testSuiteRepository;
        this.testRunRepository = testRunRepository;
        this.testResultRepository = testResultRepository;
    }

    public DashboardResponse load() {
        return load(null);
    }

    public DashboardResponse load(String projectCode) {
        User actor = currentUserService.requireUser();
        if (projectCode != null && !projectCode.isBlank()) {
            return projectDashboard(actor, projectCode.trim());
        }
        if (accessService.isAdmin(actor)) {
            return adminDashboard();
        }
        if (accessService.isProjectManager(actor)) {
            return projectManagerDashboard(actor);
        }
        if (accessService.isQa(actor)) {
            return qaDashboard(actor);
        }
        return developerDashboard(actor);
    }

    private DashboardResponse projectDashboard(User actor, String projectCode) {
        Project project = projectRepository.findByCode(projectCode)
                .orElseThrow(() -> new DashboardNotFoundException("Project was not found."));
        accessService.requireViewProject(actor, project);
        List<Long> projectIds = List.of(project.getId());
        List<Bug> bugs = bugRepository.findByProjectIdIn(projectIds);
        Map<String, Long> stats = new LinkedHashMap<>();
        stats.put("bugCount", (long) bugs.size());
        addStatusCounts(stats, bugs);
        stats.put("testCaseCount", testCaseRepository.countByProjectId(project.getId()));
        stats.put("activeTeamMemberCount", membershipRepository.countByProjectIdAndStatus(project.getId(), "ACTIVE"));
        stats.put("waitingForFixCount", countStatus(bugs, "OPEN")
                + countStatus(bugs, "IN_PROGRESS")
                + countStatus(bugs, "REOPENED"));
        addExecutionStats(stats, project.getId());
        return new DashboardResponse(actor.getRole(), stats, recentHistory(projectIds), recentRuns(project.getId()));
    }

    private DashboardResponse adminDashboard() {
        Map<String, Long> statusCounts = toCountMap(bugRepository.countStatuses());
        Map<String, Long> stats = new LinkedHashMap<>();
        stats.put("projectCount", projectRepository.count());
        stats.put("activeUserCount", userRepository.countByStatus("ACTIVE"));
        stats.put("qaCount", userRepository.countByRole("QA"));
        stats.put("developerCount", userRepository.countByRole("DEVELOPER"));
        stats.put("projectManagerCount", userRepository.countByRole("PROJECT_MANAGER"));
        stats.put("bugCount", bugRepository.count());
        addGroupedStatusCounts(stats, statusCounts);
        return new DashboardResponse("ADMIN", stats, recentHistory(null), List.of());
    }

    private DashboardResponse projectManagerDashboard(User actor) {
        List<Project> owned = projectRepository.findByOwnerId(actor.getId());
        List<Long> projectIds = owned.stream().map(Project::getId).toList();
        List<Bug> bugs = projectIds.isEmpty() ? List.of() : bugRepository.findByProjectIdIn(projectIds);
        long members = 0;
        long pending = 0;
        for (Long projectId : projectIds) {
            members += membershipRepository.countByProjectIdAndStatus(projectId, "ACTIVE");
            pending += membershipRepository.countByProjectIdAndStatus(projectId, "PENDING");
        }
        Map<String, Long> stats = new LinkedHashMap<>();
        stats.put("projectCount", (long) owned.size());
        stats.put("teamMemberCount", members);
        stats.put("pendingInvitationCount", pending);
        stats.put("bugCount", (long) bugs.size());
        addStatusCounts(stats, bugs);
        stats.put("waitingForFixCount", countStatus(bugs, "OPEN")
                + countStatus(bugs, "IN_PROGRESS")
                + countStatus(bugs, "REOPENED"));
        return new DashboardResponse("PROJECT_MANAGER", stats, recentHistory(projectIds), List.of());
    }

    private DashboardResponse qaDashboard(User actor) {
        List<Long> projectIds = accessService.visibleProjectIds(actor);
        List<Bug> bugs = projectIds.isEmpty() ? List.of() : bugRepository.findByProjectIdIn(projectIds);
        long authoredCases = testCaseRepository.countByAuthorId(actor.getId());
        long pendingInvites = membershipRepository.findByUserIdAndStatus(actor.getId(), "PENDING").size();
        Map<String, Long> stats = new LinkedHashMap<>();
        stats.put("projectCount", (long) projectIds.size());
        stats.put("readyForQaCount", countStatus(bugs, "READY_FOR_QA"));
        stats.put("reopenedCount", countStatus(bugs, "REOPENED"));
        stats.put("authoredTestCaseCount", authoredCases);
        stats.put("pendingInvitationCount", pendingInvites);
        return new DashboardResponse("QA", stats, recentHistory(projectIds), List.of());
    }

    private DashboardResponse developerDashboard(User actor) {
        List<Long> projectIds = accessService.visibleProjectIds(actor);
        List<Bug> assigned = bugRepository.findByAssigneeId(actor.getId());
        long pendingInvites = membershipRepository.findByUserIdAndStatus(actor.getId(), "PENDING").size();
        Map<String, Long> stats = new LinkedHashMap<>();
        stats.put("projectCount", (long) projectIds.size());
        stats.put("assignedBugCount", (long) assigned.size());
        stats.put("openCount", countStatus(assigned, "OPEN"));
        stats.put("inProgressCount", countStatus(assigned, "IN_PROGRESS"));
        stats.put("reopenedCount", countStatus(assigned, "REOPENED"));
        stats.put("fixedWaitingQaCount", countStatus(assigned, "FIXED") + countStatus(assigned, "READY_FOR_QA"));
        stats.put("pendingInvitationCount", pendingInvites);
        return new DashboardResponse("DEVELOPER", stats, recentHistory(projectIds), List.of());
    }

    private void addStatusCounts(Map<String, Long> stats, List<Bug> bugs) {
        Map<String, Long> counts = new LinkedHashMap<>();
        for (Bug bug : bugs) {
            counts.merge(bug.getStatus(), 1L, Long::sum);
        }
        addGroupedStatusCounts(stats, counts);
    }

    private void addGroupedStatusCounts(Map<String, Long> stats, Map<String, Long> counts) {
        stats.put("openCount", countOf(counts, "OPEN"));
        stats.put("inProgressCount", countOf(counts, "IN_PROGRESS"));
        stats.put("fixedCount", countOf(counts, "FIXED"));
        stats.put("readyForQaCount", countOf(counts, "READY_FOR_QA"));
        stats.put("reopenedCount", countOf(counts, "REOPENED"));
        stats.put("verifiedCount", countOf(counts, "VERIFIED"));
        stats.put("closedCount", countOf(counts, "CLOSED"));
    }

    private long countStatus(List<Bug> bugs, String status) {
        return bugs.stream().filter(bug -> status.equals(bug.getStatus())).count();
    }

    private List<DashboardActivityItem> recentHistory(List<Long> projectIds) {
        List<Long> ids = projectIds == null
                ? projectRepository.findAll().stream().map(Project::getId).toList()
                : projectIds;
        if (ids.isEmpty()) {
            return List.of();
        }
        List<BugHistory> rows = bugHistoryRepository.findRecentByProjectIds(
                ids,
                PageRequest.of(0, RECENT_ACTIVITY_LIMIT)
        );
        List<DashboardActivityItem> items = new ArrayList<>();
        for (BugHistory history : rows) {
            items.add(new DashboardActivityItem(
                    history.getBug().getCode(),
                    history.getEventType(),
                    history.getFieldName(),
                    history.getActor().getFullName(),
                    history.getCreatedAt()
            ));
        }
        return items;
    }

    private void addExecutionStats(Map<String, Long> stats, Long projectId) {
        Map<String, Long> runCounts = toCountMap(testRunRepository.countStatusesByProjectId(projectId));
        Map<String, Long> resultCounts = toCountMap(
                testResultRepository.countStatusesByProjectIdExcludingRunStatus(projectId, "CANCELLED")
        );
        long passed = countOf(resultCounts, "PASS");
        long failed = countOf(resultCounts, "FAIL");
        long blocked = countOf(resultCounts, "BLOCKED");
        long skipped = countOf(resultCounts, "SKIPPED");
        long notRun = countOf(resultCounts, "NOT_RUN");
        long inProgressResults = countOf(resultCounts, "IN_PROGRESS");
        long inProgressRuns = countOf(runCounts, "IN_PROGRESS");
        long completedRuns = countOf(runCounts, "COMPLETED");
        long cancelledRuns = countOf(runCounts, "CANCELLED");
        long totalExecuted = passed + failed + blocked + skipped;
        stats.put("testSuiteCount", testSuiteRepository.countByProjectId(projectId));
        stats.put("testRunCount", inProgressRuns + completedRuns + cancelledRuns);
        stats.put("inProgressRunCount", inProgressRuns);
        stats.put("completedRunCount", completedRuns);
        stats.put("cancelledRunCount", cancelledRuns);
        stats.put("passedResultCount", passed);
        stats.put("failedResultCount", failed);
        stats.put("blockedResultCount", blocked);
        stats.put("skippedResultCount", skipped);
        stats.put("notRunResultCount", notRun);
        stats.put("inProgressResultCount", inProgressResults);
        stats.put("completedResultCount", totalExecuted);
        stats.put("passRatePercent", totalExecuted == 0 ? null : Math.round(passed * 100.0 / totalExecuted));
    }

    private static Map<String, Long> toCountMap(List<Object[]> rows) {
        Map<String, Long> counts = new LinkedHashMap<>();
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

    private List<DashboardTestRunItem> recentRuns(Long projectId) {
        return testRunRepository.findByProjectIdIn(List.of(projectId)).stream()
                .sorted((left, right) -> Long.compare(right.getId(), left.getId()))
                .limit(5)
                .map(run -> new DashboardTestRunItem(run.getCode(), run.getName(), run.getStatus(), run.getCreatedAt()))
                .toList();
    }
}
