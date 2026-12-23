package com.defectflow.project;

import com.defectflow.bug.repository.BugRepository;
import com.defectflow.project.repository.ProjectMembershipRepository;
import com.defectflow.project.repository.ProjectRepository;
import com.defectflow.security.AccessService;
import com.defectflow.security.CurrentUserService;
import com.defectflow.security.ForbiddenException;
import com.defectflow.testcase.repository.TestCaseRepository;
import com.defectflow.user.User;
import com.defectflow.user.repository.UserRepository;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

@Service
@Transactional
public class ProjectService {

    private static final Set<String> ALLOWED_STATUSES = Set.of("ACTIVE", "ON_HOLD", "ARCHIVED");

    private final ProjectRepository projectRepository;
    private final UserRepository userRepository;
    private final ProjectMembershipRepository membershipRepository;
    private final BugRepository bugRepository;
    private final TestCaseRepository testCaseRepository;
    private final EntityManager entityManager;
    private final CurrentUserService currentUserService;
    private final AccessService accessService;

    public ProjectService(
            ProjectRepository projectRepository,
            UserRepository userRepository,
            ProjectMembershipRepository membershipRepository,
            BugRepository bugRepository,
            TestCaseRepository testCaseRepository,
            EntityManager entityManager,
            CurrentUserService currentUserService,
            AccessService accessService
    ) {
        this.projectRepository = projectRepository;
        this.userRepository = userRepository;
        this.membershipRepository = membershipRepository;
        this.bugRepository = bugRepository;
        this.testCaseRepository = testCaseRepository;
        this.entityManager = entityManager;
        this.currentUserService = currentUserService;
        this.accessService = accessService;
    }

    public Project create(Project project, Long requestedOwnerId) {
        User actor = currentUserService.requireUser();
        accessService.requireCreateProject(actor);

        if (project == null) {
            throw new IllegalArgumentException("Project is required.");
        }

        String code = trimToNull(project.getCode());
        if (code == null) {
            code = generateCode();
        }

        project.setId(null);
        project.setCode(code);
        project.setName(requireName(project.getName()));
        project.setDescription(normalizeDescription(project.getDescription()));
        project.setStatus(normalizeStatus(project.getStatus(), "ACTIVE"));
        project.setOwner(resolveOwnerForCreate(actor, requestedOwnerId));

        Project saved = projectRepository.save(project);
        projectRepository.flush();
        entityManager.refresh(saved);
        return saved;
    }

    @Transactional(readOnly = true)
    public List<Project> findVisible() {
        User actor = currentUserService.requireUser();
        List<Project> projects = accessService.visibleProjects(actor);
        for (Project project : projects) {
            if (project.getOwner() != null) {
                project.getOwner().getId();
            }
        }
        return projects;
    }

    @Transactional(readOnly = true)
    public Optional<Project> findVisibleById(Long id) {
        User actor = currentUserService.requireUser();
        if (id == null) {
            return Optional.empty();
        }
        Optional<Project> project = projectRepository.findById(id);
        if (project.isEmpty()) {
            return Optional.empty();
        }
        if (!accessService.canViewProject(actor, project.get())) {
            throw new ForbiddenException("You do not have access to this project.");
        }
        return project;
    }

    public Optional<Project> update(Long id, Project changes, Long requestedOwnerId) {
        User actor = currentUserService.requireUser();
        if (changes == null) {
            throw new IllegalArgumentException("Project is required.");
        }
        Optional<Project> existing = projectRepository.findById(id);
        if (existing.isEmpty()) {
            return Optional.empty();
        }
        Project project = existing.get();
        accessService.requireManageProject(actor, project);

        project.setName(requireName(changes.getName()));
        project.setDescription(normalizeDescription(changes.getDescription()));
        project.setStatus(normalizeStatus(changes.getStatus(), project.getStatus()));
        if (requestedOwnerId != null || accessService.isAdmin(actor)) {
            if (accessService.isAdmin(actor)) {
                project.setOwner(resolveOwnerForAdmin(requestedOwnerId, project.getOwner()));
            }
        }
        project.setUpdatedAt(Instant.now());

        Project saved = projectRepository.save(project);
        projectRepository.flush();
        entityManager.refresh(saved);
        return Optional.of(saved);
    }

    public boolean delete(Long id) {
        User actor = currentUserService.requireUser();
        Optional<Project> existing = projectRepository.findById(id);
        if (existing.isEmpty()) {
            return false;
        }
        accessService.requireManageProject(actor, existing.get());
        projectRepository.deleteById(id);
        projectRepository.flush();
        return true;
    }

    public ProjectResponse toResponse(Project project) {
        if (project == null || project.getId() == null) {
            return ProjectResponse.from(project);
        }
        long members = membershipRepository.countByProjectIdAndStatus(project.getId(), "ACTIVE");
        long bugs = bugRepository.countByProjectId(project.getId());
        long cases = testCaseRepository.countByProjectId(project.getId());
        return ProjectResponse.from(project, members, bugs, cases);
    }

    private User resolveOwnerForCreate(User actor, Long requestedOwnerId) {
        if (accessService.isProjectManager(actor) && !accessService.isAdmin(actor)) {
            return actor;
        }
        if (!accessService.isAdmin(actor)) {
            throw new ForbiddenException("Only a project manager or administrator can create a project.");
        }
        if (requestedOwnerId == null) {
            return null;
        }
        return requireProjectManagerOwner(requestedOwnerId);
    }

    private User resolveOwnerForAdmin(Long requestedOwnerId, User currentOwner) {
        if (requestedOwnerId == null) {
            return currentOwner;
        }
        return requireProjectManagerOwner(requestedOwnerId);
    }

    private User requireProjectManagerOwner(Long ownerId) {
        User owner = userRepository.findById(ownerId)
                .orElseThrow(() -> new IllegalArgumentException("Project owner was not found."));
        if (!"PROJECT_MANAGER".equals(owner.getRole())) {
            throw new IllegalArgumentException("Project owner must have the PROJECT_MANAGER role.");
        }
        if (!"ACTIVE".equals(owner.getStatus())) {
            throw new IllegalArgumentException("Project owner must be an active user.");
        }
        return owner;
    }

    private String generateCode() {
        long nextNumber = projectRepository.count() + 1;
        String code = "PRJ-" + nextNumber;
        while (projectRepository.existsByCode(code)) {
            nextNumber++;
            code = "PRJ-" + nextNumber;
        }
        return code;
    }

    private static String requireName(String name) {
        String normalized = trimToNull(name);
        if (normalized == null) {
            throw new IllegalArgumentException("Project name is required.");
        }
        return normalized;
    }

    private static String normalizeDescription(String description) {
        return description == null ? "" : description;
    }

    private static String normalizeStatus(String status, String fallback) {
        String normalized = trimToNull(status);
        if (normalized == null) {
            return fallback;
        }
        if (!ALLOWED_STATUSES.contains(normalized)) {
            throw new IllegalArgumentException("Project status must be ACTIVE, ON_HOLD, or ARCHIVED.");
        }
        return normalized;
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
