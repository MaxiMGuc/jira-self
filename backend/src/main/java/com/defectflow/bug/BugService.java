package com.defectflow.bug;

import com.defectflow.bug.repository.BugCommentRepository;
import com.defectflow.bug.repository.BugHistoryRepository;
import com.defectflow.bug.repository.BugRepository;
import com.defectflow.project.Project;
import com.defectflow.project.repository.ProjectMembershipRepository;
import com.defectflow.project.repository.ProjectRepository;
import com.defectflow.security.AccessService;
import com.defectflow.security.CurrentUserService;
import com.defectflow.security.ForbiddenException;
import com.defectflow.user.User;
import com.defectflow.user.repository.UserRepository;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

@Service
@Transactional
public class BugService {

    private static final Set<String> ALLOWED_PRIORITIES = Set.of("LOW", "MEDIUM", "HIGH", "CRITICAL");
    private static final Set<String> ALLOWED_SEVERITIES = Set.of("MINOR", "MAJOR", "CRITICAL", "BLOCKER");
    private static final Set<String> ALLOWED_STATUSES = Set.of(
            "OPEN", "IN_PROGRESS", "FIXED", "READY_FOR_QA", "REOPENED", "VERIFIED", "CLOSED"
    );
    private static final Map<String, Set<String>> ALLOWED_TRANSITIONS = Map.of(
            "OPEN", Set.of("IN_PROGRESS"),
            "IN_PROGRESS", Set.of("FIXED"),
            "FIXED", Set.of("READY_FOR_QA"),
            "READY_FOR_QA", Set.of("VERIFIED", "REOPENED"),
            "REOPENED", Set.of("IN_PROGRESS"),
            "VERIFIED", Set.of("CLOSED"),
            "CLOSED", Set.of("REOPENED")
    );
    private static final String INITIAL_STATUS = "OPEN";
    private static final long FIRST_BUG_NUMBER = 1001;
    private static final int COMMENT_BODY_MAX_LENGTH = 1000;

    private final BugRepository bugRepository;
    private final BugCommentRepository bugCommentRepository;
    private final BugHistoryRepository bugHistoryRepository;
    private final ProjectRepository projectRepository;
    private final ProjectMembershipRepository membershipRepository;
    private final UserRepository userRepository;
    private final EntityManager entityManager;
    private final CurrentUserService currentUserService;
    private final AccessService accessService;

    public BugService(
            BugRepository bugRepository,
            BugCommentRepository bugCommentRepository,
            BugHistoryRepository bugHistoryRepository,
            ProjectRepository projectRepository,
            ProjectMembershipRepository membershipRepository,
            UserRepository userRepository,
            EntityManager entityManager,
            CurrentUserService currentUserService,
            AccessService accessService
    ) {
        this.bugRepository = bugRepository;
        this.bugCommentRepository = bugCommentRepository;
        this.bugHistoryRepository = bugHistoryRepository;
        this.projectRepository = projectRepository;
        this.membershipRepository = membershipRepository;
        this.userRepository = userRepository;
        this.entityManager = entityManager;
        this.currentUserService = currentUserService;
        this.accessService = accessService;
    }

    public Bug create(Bug bug) {
        User actor = currentUserService.requireUser();
        if (bug == null) {
            throw new IllegalArgumentException("Bug is required.");
        }
        if (accessService.isDeveloper(actor)) {
            throw new ForbiddenException("Developers cannot create bugs.");
        }

        String code = trimToNull(bug.getCode());
        if (code == null) {
            code = generateCode();
        } else if (bugRepository.existsByCode(code)) {
            throw new IllegalArgumentException("Bug code already exists.");
        }

        Project project = requireVisibleProject(actor, bug.getProject());
        if (hasAssigneeRef(bug.getAssignee())) {
            requireCanAssign(actor, project);
        }
        User assignee = resolveOptionalAssignee(bug.getAssignee(), project);

        bug.setId(null);
        bug.setCode(code);
        bug.setTitle(requireTitle(bug.getTitle()));
        bug.setDescription(normalizeOptionalText(bug.getDescription()));
        bug.setEnvironment(normalizeOptionalText(bug.getEnvironment()));
        bug.setStatus(INITIAL_STATUS);
        bug.setPriority(requireAllowedValue(bug.getPriority(), ALLOWED_PRIORITIES,
                "Bug priority must be LOW, MEDIUM, HIGH, or CRITICAL."));
        bug.setSeverity(requireAllowedValue(bug.getSeverity(), ALLOWED_SEVERITIES,
                "Bug severity must be MINOR, MAJOR, CRITICAL, or BLOCKER."));
        bug.setProject(project);
        bug.setReporter(actor);
        bug.setAssignee(assignee);

        Bug saved = persist(bug);
        recordHistory(saved, actor, "CREATED", null, null, saved.getTitle());
        if (assignee != null) {
            recordHistory(saved, actor, "ASSIGNED", "assignee", null, labelUser(assignee));
        }
        return saved;
    }

    @Transactional(readOnly = true)
    public List<Bug> findVisible() {
        User actor = currentUserService.requireUser();
        List<Long> projectIds = accessService.visibleProjectIds(actor);
        if (projectIds.isEmpty()) {
            return List.of();
        }
        return bugRepository.findByProjectIdIn(projectIds);
    }

    @Transactional(readOnly = true)
    public Optional<Bug> findVisibleByCode(String code) {
        User actor = currentUserService.requireUser();
        Optional<Bug> existing = findByCodeInternal(code);
        if (existing.isEmpty()) {
            return Optional.empty();
        }
        accessService.requireViewProject(actor, existing.get().getProject());
        return existing;
    }

    public Optional<Bug> update(String code, Bug changes) {
        User actor = currentUserService.requireUser();
        if (changes == null) {
            throw new IllegalArgumentException("Bug is required.");
        }
        Optional<Bug> existing = findByCodeInternal(code);
        if (existing.isEmpty()) {
            return Optional.empty();
        }
        Bug bug = existing.get();
        accessService.requireViewProject(actor, bug.getProject());
        requireCanEditBug(actor, bug);

        String oldTitle = bug.getTitle();
        String oldDescription = bug.getDescription();
        String oldEnvironment = bug.getEnvironment();
        String oldPriority = bug.getPriority();
        String oldSeverity = bug.getSeverity();
        Long oldProjectId = bug.getProject().getId();
        Long oldAssigneeId = bug.getAssignee() == null ? null : bug.getAssignee().getId();
        String oldAssigneeLabel = labelUser(bug.getAssignee());

        Project nextProject = requireVisibleProject(actor, changes.getProject());
        if (!oldProjectId.equals(nextProject.getId()) && !accessService.canManageProject(actor, bug.getProject())) {
            throw new ForbiddenException("You cannot move this bug to another project.");
        }
        accessService.requireViewProject(actor, nextProject);

        User nextAssignee = bug.getAssignee();
        if (accessService.isDeveloper(actor)) {
            if (requestedAssigneeChanged(changes.getAssignee(), oldAssigneeId)) {
                throw new ForbiddenException("Developers cannot assign bugs.");
            }
            if (!oldProjectId.equals(nextProject.getId())) {
                nextAssignee = resolveOptionalAssignee(bug.getAssignee(), nextProject);
            }
        } else {
            if (requestedAssigneeChanged(changes.getAssignee(), oldAssigneeId)) {
                requireCanAssign(actor, nextProject);
            }
            nextAssignee = resolveOptionalAssignee(changes.getAssignee(), nextProject);
        }

        bug.setTitle(requireTitle(changes.getTitle()));
        bug.setDescription(normalizeOptionalText(changes.getDescription()));
        bug.setEnvironment(normalizeOptionalText(changes.getEnvironment()));
        bug.setPriority(requireAllowedValue(changes.getPriority(), ALLOWED_PRIORITIES,
                "Bug priority must be LOW, MEDIUM, HIGH, or CRITICAL."));
        bug.setSeverity(requireAllowedValue(changes.getSeverity(), ALLOWED_SEVERITIES,
                "Bug severity must be MINOR, MAJOR, CRITICAL, or BLOCKER."));
        bug.setProject(nextProject);
        bug.setAssignee(nextAssignee);
        bug.setUpdatedAt(Instant.now());

        Bug saved = persist(bug);
        recordIfChanged(saved, actor, "title", oldTitle, saved.getTitle());
        recordIfChanged(saved, actor, "description", oldDescription, saved.getDescription());
        recordIfChanged(saved, actor, "environment", oldEnvironment, saved.getEnvironment());
        recordIfChanged(saved, actor, "priority", oldPriority, saved.getPriority());
        recordIfChanged(saved, actor, "severity", oldSeverity, saved.getSeverity());
        recordIfChanged(saved, actor, "project", String.valueOf(oldProjectId), String.valueOf(saved.getProject().getId()));
        Long newAssigneeId = saved.getAssignee() == null ? null : saved.getAssignee().getId();
        if (!Objects.equals(oldAssigneeId, newAssigneeId)) {
            recordHistory(saved, actor, "ASSIGNED", "assignee", oldAssigneeLabel, labelUser(saved.getAssignee()));
        }
        return Optional.of(saved);
    }

    public Optional<Bug> changeStatus(String code, String requestedStatus, String reason) {
        User actor = currentUserService.requireUser();
        Optional<Bug> existing = findByCodeInternal(code);
        if (existing.isEmpty()) {
            return Optional.empty();
        }
        Bug bug = existing.get();
        accessService.requireViewProject(actor, bug.getProject());

        String nextStatus = requireAllowedValue(
                requestedStatus,
                ALLOWED_STATUSES,
                "Bug status must be OPEN, IN_PROGRESS, FIXED, READY_FOR_QA, REOPENED, VERIFIED, or CLOSED."
        );
        Set<String> allowedNext = ALLOWED_TRANSITIONS.getOrDefault(bug.getStatus(), Set.of());
        if (!allowedNext.contains(nextStatus)) {
            throw new IllegalArgumentException("This status change is not allowed for the current bug state.");
        }
        requireAllowedTransitionForRole(actor, bug, nextStatus);

        boolean reopeningClosed = "CLOSED".equals(bug.getStatus()) && "REOPENED".equals(nextStatus);
        String reopenReason = null;
        if (reopeningClosed) {
            reopenReason = requireReopenReason(reason);
        }

        String previous = bug.getStatus();
        String oldAssigneeLabel = labelUser(bug.getAssignee());
        if (reopeningClosed && !isEligibleAssignee(bug.getAssignee(), bug.getProject())) {
            bug.setAssignee(null);
        }
        bug.setStatus(nextStatus);
        bug.setUpdatedAt(Instant.now());
        Bug saved = persist(bug);
        if (!Objects.equals(oldAssigneeLabel, labelUser(saved.getAssignee()))) {
            recordHistory(saved, actor, "ASSIGNED", "assignee", oldAssigneeLabel, labelUser(saved.getAssignee()));
        }
        recordHistory(saved, actor, "STATUS_CHANGED", "status", previous, nextStatus);
        if (reopenReason != null) {
            saveComment(saved, actor, reopenReason);
        }
        return Optional.of(saved);
    }

    public Optional<Bug> assignDeveloper(String code, Long assigneeId) {
        User actor = currentUserService.requireUser();
        Optional<Bug> existing = findByCodeInternal(code);
        if (existing.isEmpty()) {
            return Optional.empty();
        }
        Bug bug = existing.get();
        accessService.requireViewProject(actor, bug.getProject());
        requireCanAssign(actor, bug.getProject());

        Long oldAssigneeId = bug.getAssignee() == null ? null : bug.getAssignee().getId();
        String oldAssigneeLabel = labelUser(bug.getAssignee());
        User nextAssignee = resolveOptionalAssignee(idOnlyUser(assigneeId), bug.getProject());
        if (Objects.equals(oldAssigneeId, nextAssignee == null ? null : nextAssignee.getId())) {
            return Optional.of(bug);
        }

        bug.setAssignee(nextAssignee);
        bug.setUpdatedAt(Instant.now());
        Bug saved = persist(bug);
        recordHistory(saved, actor, "ASSIGNED", "assignee", oldAssigneeLabel, labelUser(saved.getAssignee()));
        return Optional.of(saved);
    }

    @Transactional(readOnly = true)
    public List<BugComment> findComments(String code) {
        Bug bug = requireVisibleBug(code);
        return bugCommentRepository.findByBugIdWithAuthorOrdered(bug.getId());
    }

    public BugComment addComment(String code, String body) {
        User actor = currentUserService.requireUser();
        Bug bug = requireVisibleBug(code);
        String text = requireCommentBody(body);

        return saveComment(bug, actor, text);
    }

    @Transactional(readOnly = true)
    public List<BugHistory> findHistory(String code) {
        Bug bug = requireVisibleBug(code);
        return bugHistoryRepository.findByBugIdOrdered(bug.getId());
    }

    @Transactional(readOnly = true)
    public List<User> listAssignableDevelopers(Long projectId) {
        User actor = currentUserService.requireUser();
        Project project = projectRepository.findById(projectId)
                .orElseThrow(() -> new IllegalArgumentException("Project was not found."));
        accessService.requireManageProject(actor, project);
        return membershipRepository.findByProjectIdOrderByIdAsc(projectId).stream()
                .filter(membership -> "ACTIVE".equals(membership.getStatus()))
                .map(membership -> membership.getUser())
                .filter(user -> "DEVELOPER".equals(user.getRole()) && "ACTIVE".equals(user.getStatus()))
                .toList();
    }

    private Bug requireVisibleBug(String code) {
        User actor = currentUserService.requireUser();
        Bug bug = findByCodeInternal(code)
                .orElseThrow(() -> new ResourceNotFoundException("Bug was not found."));
        accessService.requireViewProject(actor, bug.getProject());
        return bug;
    }

    private Optional<Bug> findByCodeInternal(String code) {
        String normalized = trimToNull(code);
        if (normalized == null) {
            throw new IllegalArgumentException("Bug code is required.");
        }
        return bugRepository.findByCode(normalized);
    }

    private Project requireVisibleProject(User actor, Project projectRef) {
        if (projectRef == null || projectRef.getId() == null) {
            throw new IllegalArgumentException("Project is required.");
        }
        Project project = projectRepository.findById(projectRef.getId())
                .orElseThrow(() -> new IllegalArgumentException("Project was not found."));
        accessService.requireViewProject(actor, project);
        return project;
    }

    private BugComment saveComment(Bug bug, User actor, String text) {
        BugComment comment = new BugComment();
        comment.setBug(bug);
        comment.setAuthor(actor);
        comment.setBody(text);

        BugComment saved = bugCommentRepository.save(comment);
        bugCommentRepository.flush();
        entityManager.refresh(saved);
        saved.getAuthor().getFullName();
        return saved;
    }

    private void requireCanAssign(User actor, Project project) {
        if (!accessService.canManageProject(actor, project)) {
            throw new ForbiddenException("Only an administrator or the project owner can assign a developer.");
        }
    }

    private static User idOnlyUser(Long id) {
        if (id == null) {
            return null;
        }
        User user = new User();
        user.setId(id);
        return user;
    }

    private static boolean hasAssigneeRef(User assigneeRef) {
        return assigneeRef != null && assigneeRef.getId() != null;
    }

    private boolean isEligibleAssignee(User assignee, Project project) {
        if (assignee == null || assignee.getId() == null || project == null || project.getId() == null) {
            return false;
        }
        User loaded = userRepository.findById(assignee.getId()).orElse(null);
        if (loaded == null || !"DEVELOPER".equals(loaded.getRole()) || !"ACTIVE".equals(loaded.getStatus())) {
            return false;
        }
        return membershipRepository.existsByProjectIdAndUserIdAndStatus(project.getId(), loaded.getId(), "ACTIVE");
    }

    private User resolveOptionalAssignee(User assigneeRef, Project project) {
        if (assigneeRef == null || assigneeRef.getId() == null) {
            return null;
        }
        User assignee = userRepository.findById(assigneeRef.getId())
                .orElseThrow(() -> new IllegalArgumentException("Assignee was not found."));
        if (!"DEVELOPER".equals(assignee.getRole())) {
            throw new IllegalArgumentException("Assignee must have the DEVELOPER role.");
        }
        if (!"ACTIVE".equals(assignee.getStatus())) {
            throw new IllegalArgumentException("Assignee must be an active user.");
        }
        boolean activeMember = membershipRepository.existsByProjectIdAndUserIdAndStatus(
                project.getId(),
                assignee.getId(),
                "ACTIVE"
        );
        if (!activeMember) {
            throw new IllegalArgumentException("Assignee must be an active developer in this project.");
        }
        return assignee;
    }

    private void requireCanEditBug(User actor, Bug bug) {
        if (accessService.isAdmin(actor) || accessService.isProjectManager(actor) || accessService.isQa(actor)) {
            if (accessService.isProjectManager(actor) && !accessService.canManageProject(actor, bug.getProject())
                    && !accessService.isActiveMember(actor, bug.getProject().getId())) {
                throw new ForbiddenException("You cannot edit bugs in this project.");
            }
            return;
        }
        if (accessService.isDeveloper(actor)
                && bug.getAssignee() != null
                && actor.getId().equals(bug.getAssignee().getId())) {
            return;
        }
        throw new ForbiddenException("You cannot edit this bug.");
    }

    private void requireAllowedTransitionForRole(User actor, Bug bug, String nextStatus) {
        if (accessService.isAdmin(actor) || accessService.canManageProject(actor, bug.getProject())) {
            return;
        }
        if (accessService.isQa(actor)) {
            if ("CLOSED".equals(bug.getStatus()) && "REOPENED".equals(nextStatus)
                    && accessService.isActiveMember(actor, bug.getProject().getId())) {
                return;
            }
            if (("READY_FOR_QA".equals(bug.getStatus()) && Set.of("VERIFIED", "REOPENED").contains(nextStatus))
                    || ("VERIFIED".equals(bug.getStatus()) && "CLOSED".equals(nextStatus))) {
                return;
            }
            throw new ForbiddenException("QA can only verify, reopen, or close bugs in the QA states.");
        }
        if (accessService.isDeveloper(actor)) {
            if ("CLOSED".equals(bug.getStatus()) && "REOPENED".equals(nextStatus)) {
                throw new ForbiddenException("Developers cannot reopen closed bugs.");
            }
            boolean assigned = bug.getAssignee() != null && actor.getId().equals(bug.getAssignee().getId());
            if (!assigned) {
                throw new ForbiddenException("Developers can change status only on assigned bugs.");
            }
            if (("OPEN".equals(bug.getStatus()) && "IN_PROGRESS".equals(nextStatus))
                    || ("IN_PROGRESS".equals(bug.getStatus()) && "FIXED".equals(nextStatus))
                    || ("FIXED".equals(bug.getStatus()) && "READY_FOR_QA".equals(nextStatus))
                    || ("REOPENED".equals(bug.getStatus()) && "IN_PROGRESS".equals(nextStatus))) {
                return;
            }
            throw new ForbiddenException("This status change is not allowed for a developer.");
        }
        throw new ForbiddenException("This status change is not allowed.");
    }

    private boolean requestedAssigneeChanged(User requested, Long currentAssigneeId) {
        Long requestedId = requested == null ? null : requested.getId();
        return !Objects.equals(requestedId, currentAssigneeId);
    }

    private Bug persist(Bug bug) {
        Bug saved = bugRepository.save(bug);
        bugRepository.flush();
        entityManager.refresh(saved);
        return saved;
    }

    private void recordIfChanged(Bug bug, User actor, String field, String oldValue, String newValue) {
        if (Objects.equals(oldValue, newValue)) {
            return;
        }
        recordHistory(bug, actor, "FIELD_CHANGED", field, oldValue, newValue);
    }

    private void recordHistory(Bug bug, User actor, String eventType, String field, String oldValue, String newValue) {
        BugHistory history = new BugHistory();
        history.setBug(bug);
        history.setActor(actor);
        history.setEventType(eventType);
        history.setFieldName(field);
        history.setOldValue(truncate(oldValue));
        history.setNewValue(truncate(newValue));
        bugHistoryRepository.save(history);
    }

    private static String labelUser(User user) {
        return user == null ? null : user.getUsername();
    }

    private static String truncate(String value) {
        if (value == null) {
            return null;
        }
        return value.length() <= 2000 ? value : value.substring(0, 2000);
    }

    private String generateCode() {
        long nextNumber = FIRST_BUG_NUMBER;
        String code = "BUG-" + nextNumber;
        while (bugRepository.existsByCode(code)) {
            nextNumber++;
            code = "BUG-" + nextNumber;
        }
        return code;
    }

    private static String requireReopenReason(String reason) {
        String normalized = trimToNull(reason);
        if (normalized == null) {
            throw new IllegalArgumentException("A reopening reason is required.");
        }
        if (normalized.length() > COMMENT_BODY_MAX_LENGTH) {
            throw new IllegalArgumentException("Reopening reason must be 1000 characters or fewer.");
        }
        return normalized;
    }

    private static String requireCommentBody(String body) {
        String normalized = trimToNull(body);
        if (normalized == null) {
            throw new IllegalArgumentException("Comment text is required.");
        }
        if (normalized.length() > COMMENT_BODY_MAX_LENGTH) {
            throw new IllegalArgumentException("Comment text must be 1000 characters or fewer.");
        }
        return normalized;
    }

    private static String requireTitle(String title) {
        String normalized = trimToNull(title);
        if (normalized == null) {
            throw new IllegalArgumentException("Bug title is required.");
        }
        return normalized;
    }

    private static String requireAllowedValue(String value, Set<String> allowed, String errorMessage) {
        String normalized = trimToNull(value);
        if (normalized == null || !allowed.contains(normalized)) {
            throw new IllegalArgumentException(errorMessage);
        }
        return normalized;
    }

    private static String normalizeOptionalText(String value) {
        return value == null ? "" : value;
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
