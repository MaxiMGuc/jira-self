package com.defectflow.security;

import com.defectflow.project.Project;
import com.defectflow.project.repository.ProjectMembershipRepository;
import com.defectflow.project.repository.ProjectRepository;
import com.defectflow.user.User;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

@Service
public class AccessService {

    private final ProjectRepository projectRepository;
    private final ProjectMembershipRepository membershipRepository;

    public AccessService(
            ProjectRepository projectRepository,
            ProjectMembershipRepository membershipRepository
    ) {
        this.projectRepository = projectRepository;
        this.membershipRepository = membershipRepository;
    }

    public boolean isAdmin(User user) {
        return user != null && "ADMIN".equals(user.getRole());
    }

    public boolean isProjectManager(User user) {
        return user != null && "PROJECT_MANAGER".equals(user.getRole());
    }

    public boolean isQa(User user) {
        return user != null && "QA".equals(user.getRole());
    }

    public boolean isDeveloper(User user) {
        return user != null && "DEVELOPER".equals(user.getRole());
    }

    public boolean isOwner(User user, Project project) {
        return user != null
                && project != null
                && project.getOwner() != null
                && user.getId().equals(project.getOwner().getId());
    }

    public boolean isActiveMember(User user, Long projectId) {
        return user != null
                && projectId != null
                && membershipRepository.existsByProjectIdAndUserIdAndStatus(projectId, user.getId(), "ACTIVE");
    }

    public boolean canViewProject(User user, Project project) {
        if (user == null || project == null) {
            return false;
        }
        if (isAdmin(user)) {
            return true;
        }
        if (isOwner(user, project)) {
            return true;
        }
        return isActiveMember(user, project.getId());
    }

    public boolean canManageProject(User user, Project project) {
        return isAdmin(user) || isOwner(user, project);
    }

    public void requireViewProject(User user, Project project) {
        if (!canViewProject(user, project)) {
            throw new ForbiddenException("You do not have access to this project.");
        }
    }

    public void requireManageProject(User user, Project project) {
        if (!canManageProject(user, project)) {
            throw new ForbiddenException("You cannot manage this project.");
        }
    }

    public boolean canManageReleases(User user, Project project) {
        return canManageProject(user, project);
    }

    public void requireManageReleases(User user, Project project) {
        if (!canManageReleases(user, project)) {
            throw new ForbiddenException("You cannot change releases in this project.");
        }
    }

    public void requireCreateProject(User user) {
        if (!isAdmin(user) && !isProjectManager(user)) {
            throw new ForbiddenException("Only a project manager or administrator can create a project.");
        }
    }

    public void requireAdmin(User user) {
        if (!isAdmin(user)) {
            throw new ForbiddenException("Administrator access is required.");
        }
    }

    public boolean canManageSuites(User user, Project project) {
        if (!canViewProject(user, project)) {
            return false;
        }
        return isAdmin(user) || isOwner(user, project) || isQa(user);
    }

    public boolean canCreateRuns(User user, Project project) {
        return canManageSuites(user, project);
    }

    public boolean canExecuteTests(User user, Project project) {
        return canViewProject(user, project) && (isAdmin(user) || isQa(user));
    }

    public boolean canCompleteRuns(User user, Project project) {
        return canExecuteTests(user, project);
    }

    public boolean canCancelRuns(User user, Project project) {
        return isAdmin(user) || isOwner(user, project);
    }

    public boolean canCreateBugFromFailure(User user, Project project) {
        if (isDeveloper(user) || !canViewProject(user, project)) {
            return false;
        }
        return isAdmin(user) || isOwner(user, project) || isQa(user);
    }

    public void requireManageSuites(User user, Project project) {
        if (!canManageSuites(user, project)) {
            throw new ForbiddenException("You cannot change test suites in this project.");
        }
    }

    public void requireCreateRuns(User user, Project project) {
        if (!canCreateRuns(user, project)) {
            throw new ForbiddenException("You cannot create test runs in this project.");
        }
    }

    public void requireExecuteTests(User user, Project project) {
        if (!canExecuteTests(user, project)) {
            throw new ForbiddenException("You cannot record test execution results.");
        }
    }

    public void requireCompleteRuns(User user, Project project) {
        if (!canCompleteRuns(user, project)) {
            throw new ForbiddenException("You cannot complete this test run.");
        }
    }

    public void requireCancelRuns(User user, Project project) {
        if (!canCancelRuns(user, project)) {
            throw new ForbiddenException("You cannot cancel this test run.");
        }
    }

    public void requireCreateBugFromFailure(User user, Project project) {
        if (!canCreateBugFromFailure(user, project)) {
            throw new ForbiddenException("You cannot create a bug from this test result.");
        }
    }

    @Transactional(readOnly = true)
    public List<Long> visibleProjectIds(User user) {
        if (isAdmin(user)) {
            return projectRepository.findAll().stream().map(Project::getId).toList();
        }
        Set<Long> ids = new LinkedHashSet<>();
        if (isProjectManager(user)) {
            for (Project project : projectRepository.findByOwnerId(user.getId())) {
                ids.add(project.getId());
            }
        }
        ids.addAll(membershipRepository.findActiveProjectIdsByUserId(user.getId()));
        return new ArrayList<>(ids);
    }

    @Transactional(readOnly = true)
    public List<Project> visibleProjects(User user) {
        if (isAdmin(user)) {
            return projectRepository.findAll();
        }
        List<Long> ids = visibleProjectIds(user);
        if (ids.isEmpty()) {
            return List.of();
        }
        return projectRepository.findByIdIn(ids);
    }
}
