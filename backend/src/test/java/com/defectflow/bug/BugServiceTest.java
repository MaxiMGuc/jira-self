package com.defectflow.bug;

import com.defectflow.project.Project;
import com.defectflow.project.repository.ProjectRepository;
import com.defectflow.security.AppUserDetails;
import com.defectflow.support.TestUsers;
import com.defectflow.user.User;
import com.defectflow.user.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@Transactional
class BugServiceTest {

    @Autowired
    private BugService bugService;

    @Autowired
    private ProjectRepository projectRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private User actor;

    @BeforeEach
    void authenticateAdmin() {
        actor = TestUsers.persist(userRepository, passwordEncoder, "ADMIN");
        AppUserDetails details = new AppUserDetails(actor);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(details, details.getPassword(), details.getAuthorities())
        );
    }

    @AfterEach
    void clearSecurity() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void createsAndRetrievesBugAgainstPostgres() {
        Project project = persistProject();
        User reporter = persistUser();

        Bug toCreate = newBug(project, reporter, null);
        toCreate.setCode(uniqueBugCode());
        toCreate.setDescription(null);
        toCreate.setEnvironment(null);
        toCreate.setStatus("CLOSED");

        Bug saved = bugService.create(toCreate);

        assertNotNull(saved.getId(), "PostgreSQL should generate the bug id");
        assertEquals("OPEN", saved.getStatus());
        assertEquals("", saved.getDescription());
        assertEquals("", saved.getEnvironment());
        assertEquals("HIGH", saved.getPriority());
        assertEquals("MAJOR", saved.getSeverity());
        assertEquals(project.getId(), saved.getProject().getId());
        assertEquals(actor.getId(), saved.getReporter().getId());

        Optional<Bug> found = bugService.findVisibleByCode(saved.getCode());
        assertTrue(found.isPresent());
        assertEquals(saved.getId(), found.get().getId());
        assertEquals(saved.getCode(), found.get().getCode());
    }

    @Test
    void unknownCodeReturnsEmpty() {
        Optional<Bug> missing = bugService.findVisibleByCode("BUG-MISSING-" + uniqueSuffix());
        assertTrue(missing.isEmpty());
    }

    @Test
    void missingProjectIsRejected() {
        User reporter = persistUser();
        Project missingProject = new Project();
        missingProject.setId(Long.MAX_VALUE);

        Bug toCreate = newBug(missingProject, reporter, null);

        IllegalArgumentException error = assertThrows(
                IllegalArgumentException.class,
                () -> bugService.create(toCreate)
        );
        assertEquals("Project was not found.", error.getMessage());
    }

    @Test
    void unknownAssigneeIsRejected() {
        Project project = persistProject();
        User reporter = persistUser();
        User missingAssignee = new User();
        missingAssignee.setId(Long.MAX_VALUE);

        Bug toCreate = newBug(project, reporter, missingAssignee);

        IllegalArgumentException error = assertThrows(
                IllegalArgumentException.class,
                () -> bugService.create(toCreate)
        );
        assertEquals("Assignee was not found.", error.getMessage());
    }

    @Test
    void invalidPriorityOrSeverityIsRejected() {
        Project project = persistProject();
        User reporter = persistUser();

        Bug invalidPriority = newBug(project, reporter, null);
        invalidPriority.setPriority("URGENT");
        IllegalArgumentException priorityError = assertThrows(
                IllegalArgumentException.class,
                () -> bugService.create(invalidPriority)
        );
        assertEquals("Bug priority must be LOW, MEDIUM, HIGH, or CRITICAL.", priorityError.getMessage());

        Bug invalidSeverity = newBug(project, reporter, null);
        invalidSeverity.setSeverity("CATASTROPHIC");
        IllegalArgumentException severityError = assertThrows(
                IllegalArgumentException.class,
                () -> bugService.create(invalidSeverity)
        );
        assertEquals("Bug severity must be MINOR, MAJOR, CRITICAL, or BLOCKER.", severityError.getMessage());
    }

    private Project persistProject() {
        Project project = new Project();
        project.setCode("PRJ-" + uniqueSuffix());
        project.setName("Bug Service Test Project");
        project.setDescription("");
        project.setStatus("ACTIVE");
        return projectRepository.saveAndFlush(project);
    }

    private User persistUser() {
        String suffix = uniqueSuffix();
        User user = new User();
        user.setCode("USR-" + suffix);
        user.setUsername("bugtest_" + suffix);
        user.setFullName("Bug Service Test User");
        user.setEmail("bugtest_" + suffix + "@example.test");
        user.setPasswordHash("test-hash-not-a-password");
        user.setRole("QA");
        user.setStatus("ACTIVE");
        return userRepository.saveAndFlush(user);
    }

    private static Bug newBug(Project project, User reporter, User assignee) {
        Bug bug = new Bug();
        bug.setTitle("Login button does not submit");
        bug.setPriority("HIGH");
        bug.setSeverity("MAJOR");
        bug.setProject(project);
        bug.setReporter(reporter);
        bug.setAssignee(assignee);
        return bug;
    }

    private static String uniqueBugCode() {
        return "BUG-IT-" + uniqueSuffix();
    }

    private static String uniqueSuffix() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }
}
