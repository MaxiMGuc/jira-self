package com.defectflow.project;

import com.defectflow.bug.Bug;
import com.defectflow.bug.BugHistory;
import com.defectflow.bug.repository.BugHistoryRepository;
import com.defectflow.bug.repository.BugRepository;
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

@Service
@Transactional
public class ProjectMembershipService {

    private final ProjectRepository projectRepository;
    private final ProjectMembershipRepository membershipRepository;
    private final UserRepository userRepository;
    private final BugRepository bugRepository;
    private final BugHistoryRepository bugHistoryRepository;
    private final EntityManager entityManager;
    private final CurrentUserService currentUserService;
    private final AccessService accessService;

    public ProjectMembershipService(
            ProjectRepository projectRepository,
            ProjectMembershipRepository membershipRepository,
            UserRepository userRepository,
            BugRepository bugRepository,
            BugHistoryRepository bugHistoryRepository,
            EntityManager entityManager,
            CurrentUserService currentUserService,
            AccessService accessService
    ) {
        this.projectRepository = projectRepository;
        this.membershipRepository = membershipRepository;
        this.userRepository = userRepository;
        this.bugRepository = bugRepository;
        this.bugHistoryRepository = bugHistoryRepository;
        this.entityManager = entityManager;
        this.currentUserService = currentUserService;
        this.accessService = accessService;
    }

    public ProjectMembership invite(Long projectId, Long userId) {
        User actor = currentUserService.requireUser();
        Project project = requireProject(projectId);
        accessService.requireManageProject(actor, project);

        User invitee = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("User was not found."));
        if (!"ACTIVE".equals(invitee.getStatus())) {
            throw new IllegalArgumentException("Only an active user can be invited.");
        }
        if (!"QA".equals(invitee.getRole()) && !"DEVELOPER".equals(invitee.getRole())) {
            throw new IllegalArgumentException("Only QA and DEVELOPER accounts can be invited.");
        }
        if (project.getOwner() != null && invitee.getId().equals(project.getOwner().getId())) {
            throw new IllegalArgumentException("The project owner is already part of this project.");
        }

        return membershipRepository.findByProjectIdAndUserId(projectId, userId)
                .map(existing -> reuseMembership(existing, actor))
                .orElseGet(() -> persist(newMembership(project, invitee, actor, "PENDING")));
    }

    @Transactional(readOnly = true)
    public List<ProjectMembership> listMembers(Long projectId) {
        User actor = currentUserService.requireUser();
        Project project = requireProject(projectId);
        accessService.requireViewProject(actor, project);
        return membershipRepository.findByProjectIdOrderByIdAsc(projectId);
    }

    @Transactional(readOnly = true)
    public List<ProjectMembership> listForUser(Long userId) {
        return membershipRepository.findByUserIdOrderByIdAsc(userId);
    }

    @Transactional(readOnly = true)
    public List<ProjectMembership> myInvitations() {
        User actor = currentUserService.requireUser();
        return membershipRepository.findByUserIdAndStatus(actor.getId(), "PENDING");
    }

    public ProjectMembership accept(Long membershipId) {
        return respond(membershipId, "ACTIVE");
    }

    public ProjectMembership decline(Long membershipId) {
        return respond(membershipId, "DECLINED");
    }

    public ProjectMembership cancel(Long membershipId) {
        User actor = currentUserService.requireUser();
        ProjectMembership membership = requireMembership(membershipId);
        accessService.requireManageProject(actor, membership.getProject());
        if (!"PENDING".equals(membership.getStatus())) {
            throw new IllegalArgumentException("Only a pending invitation can be cancelled.");
        }
        membershipRepository.delete(membership);
        membershipRepository.flush();
        return membership;
    }

    public void removeMember(Long projectId, Long userId) {
        User actor = currentUserService.requireUser();
        Project project = requireProject(projectId);
        accessService.requireManageProject(actor, project);
        ProjectMembership membership = membershipRepository.findByProjectIdAndUserId(projectId, userId)
                .orElseThrow(() -> new IllegalArgumentException("Project member was not found."));
        unassignBugs(projectId, userId);
        membershipRepository.delete(membership);
        membershipRepository.flush();
    }

    private ProjectMembership respond(Long membershipId, String nextStatus) {
        User actor = currentUserService.requireUser();
        ProjectMembership membership = requireMembership(membershipId);
        if (!membership.getUser().getId().equals(actor.getId())) {
            throw new ForbiddenException("You can only respond to your own invitations.");
        }
        if (!"PENDING".equals(membership.getStatus())) {
            throw new IllegalArgumentException("This invitation is no longer pending.");
        }
        membership.setStatus(nextStatus);
        membership.setRespondedAt(Instant.now());
        return persist(membership);
    }

    private ProjectMembership reuseMembership(ProjectMembership existing, User actor) {
        if ("ACTIVE".equals(existing.getStatus()) || "PENDING".equals(existing.getStatus())) {
            throw new IllegalArgumentException("This user is already invited or is a member of the project.");
        }
        existing.setStatus("PENDING");
        existing.setInvitedBy(actor);
        existing.setRespondedAt(null);
        return persist(existing);
    }

    private ProjectMembership newMembership(Project project, User invitee, User actor, String status) {
        ProjectMembership membership = new ProjectMembership();
        membership.setProject(project);
        membership.setUser(invitee);
        membership.setInvitedBy(actor);
        membership.setStatus(status);
        return membership;
    }

    private void unassignBugs(Long projectId, Long userId) {
        User actor = currentUserService.requireUser();
        for (Bug bug : bugRepository.findByProjectIdAndAssigneeId(projectId, userId)) {
            User previous = bug.getAssignee();
            String oldLabel = previous == null ? null : previous.getUsername();
            bug.setAssignee(null);
            bug.setUpdatedAt(Instant.now());
            bugRepository.save(bug);
            BugHistory history = new BugHistory();
            history.setBug(bug);
            history.setActor(actor);
            history.setEventType("ASSIGNED");
            history.setFieldName("assignee");
            history.setOldValue(oldLabel);
            history.setNewValue(null);
            bugHistoryRepository.save(history);
        }
        bugRepository.flush();
    }

    private Project requireProject(Long projectId) {
        return projectRepository.findById(projectId)
                .orElseThrow(() -> new IllegalArgumentException("Project was not found."));
    }

    private ProjectMembership requireMembership(Long membershipId) {
        return membershipRepository.findById(membershipId)
                .orElseThrow(() -> new IllegalArgumentException("Invitation was not found."));
    }

    private ProjectMembership persist(ProjectMembership membership) {
        ProjectMembership saved = membershipRepository.save(membership);
        membershipRepository.flush();
        entityManager.refresh(saved);
        saved.getUser().getFullName();
        saved.getInvitedBy().getFullName();
        saved.getProject().getName();
        return saved;
    }
}
