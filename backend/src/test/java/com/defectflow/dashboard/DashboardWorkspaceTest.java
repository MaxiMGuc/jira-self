package com.defectflow.dashboard;

import com.defectflow.project.Project;
import com.defectflow.project.ProjectMembership;
import com.defectflow.project.repository.ProjectMembershipRepository;
import com.defectflow.project.repository.ProjectRepository;
import com.defectflow.support.TestUsers;
import com.defectflow.testcase.TestCase;
import com.defectflow.testcase.repository.TestCaseRepository;
import com.defectflow.user.User;
import com.defectflow.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class DashboardWorkspaceTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ProjectRepository projectRepository;

    @Autowired
    private ProjectMembershipRepository membershipRepository;

    @Autowired
    private TestCaseRepository testCaseRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void adminSeesAllProjectsWhileManagersSeeOnlyOwned() throws Exception {
        User admin = TestUsers.persist(userRepository, passwordEncoder, "ADMIN");
        User firstPm = TestUsers.persist(userRepository, passwordEncoder, "PROJECT_MANAGER");
        User secondPm = TestUsers.persist(userRepository, passwordEncoder, "PROJECT_MANAGER");
        Project first = persistProject(firstPm, "First workspace");
        Project second = persistProject(secondPm, "Second workspace");

        mockMvc.perform(get("/api/projects").with(TestUsers.session(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].code").value(hasItem(first.getCode())))
                .andExpect(jsonPath("$[*].code").value(hasItem(second.getCode())));

        mockMvc.perform(get("/api/projects").with(TestUsers.session(firstPm)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].code").value(hasItem(first.getCode())))
                .andExpect(jsonPath("$[*].code").value(not(hasItem(second.getCode()))));
    }

    @Test
    void qaAndDeveloperSeeOnlyActiveMembershipProjects() throws Exception {
        User admin = TestUsers.persist(userRepository, passwordEncoder, "ADMIN");
        User qa = TestUsers.persist(userRepository, passwordEncoder, "QA");
        User developer = TestUsers.persist(userRepository, passwordEncoder, "DEVELOPER");
        User manager = TestUsers.persist(userRepository, passwordEncoder, "PROJECT_MANAGER");
        Project active = persistProject(manager, "Active membership");
        Project pending = persistProject(manager, "Pending membership");
        persistMembership(active, qa, "ACTIVE", admin);
        persistMembership(pending, qa, "PENDING", admin);
        persistMembership(active, developer, "ACTIVE", admin);

        mockMvc.perform(get("/api/projects").with(TestUsers.session(qa)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].code").value(hasItem(active.getCode())))
                .andExpect(jsonPath("$[*].code").value(not(hasItem(pending.getCode()))));

        mockMvc.perform(get("/api/projects").with(TestUsers.session(developer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].code").value(hasItem(active.getCode())))
                .andExpect(jsonPath("$[*].code").value(not(hasItem(pending.getCode()))));
    }

    @Test
    void projectDashboardIsForbiddenToOutsidersAndUnknownCodeIsNotFound() throws Exception {
        User firstPm = TestUsers.persist(userRepository, passwordEncoder, "PROJECT_MANAGER");
        User secondPm = TestUsers.persist(userRepository, passwordEncoder, "PROJECT_MANAGER");
        User qa = TestUsers.persist(userRepository, passwordEncoder, "QA");
        Project owned = persistProject(firstPm, "Owned workspace");

        mockMvc.perform(get("/api/dashboard").param("projectCode", owned.getCode())
                        .with(TestUsers.session(secondPm)))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/dashboard").param("projectCode", owned.getCode())
                        .with(TestUsers.session(qa)))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/dashboard").param("projectCode", "PRJ-MISSING")
                        .with(TestUsers.session(firstPm)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Project was not found."));
    }

    @Test
    void projectStatisticsAndBugsStayInsideTheSelectedProject() throws Exception {
        User admin = TestUsers.persist(userRepository, passwordEncoder, "ADMIN");
        User firstPm = TestUsers.persist(userRepository, passwordEncoder, "PROJECT_MANAGER");
        User secondPm = TestUsers.persist(userRepository, passwordEncoder, "PROJECT_MANAGER");
        User qa = TestUsers.persist(userRepository, passwordEncoder, "QA");
        Project first = persistProject(firstPm, "Alpha");
        Project second = persistProject(secondPm, "Beta");
        persistMembership(first, qa, "ACTIVE", admin);
        persistTestCase(first, qa);
        String firstOpen = uniqueBugCode();
        String firstProgress = uniqueBugCode();
        String secondOpen = uniqueBugCode();
        createBug(admin, firstOpen, first.getId());
        createBug(admin, firstProgress, first.getId());
        createBug(admin, secondOpen, second.getId());
        patchStatus(admin, firstProgress, "IN_PROGRESS");

        mockMvc.perform(get("/api/dashboard").param("projectCode", first.getCode())
                        .with(TestUsers.session(firstPm)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stats.bugCount").value(2))
                .andExpect(jsonPath("$.stats.openCount").value(1))
                .andExpect(jsonPath("$.stats.inProgressCount").value(1))
                .andExpect(jsonPath("$.stats.fixedCount").value(0))
                .andExpect(jsonPath("$.stats.testCaseCount").value(1))
                .andExpect(jsonPath("$.stats.activeTeamMemberCount").value(1));

        mockMvc.perform(get("/api/dashboard").param("projectCode", second.getCode())
                        .with(TestUsers.session(firstPm)))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/dashboard").param("projectCode", second.getCode())
                        .with(TestUsers.session(secondPm)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stats.bugCount").value(1))
                .andExpect(jsonPath("$.stats.openCount").value(1))
                .andExpect(jsonPath("$.stats.inProgressCount").value(0));

        mockMvc.perform(get("/api/bugs").with(TestUsers.session(qa)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].code").value(hasItem(firstOpen)))
                .andExpect(jsonPath("$[*].code").value(hasItem(firstProgress)))
                .andExpect(jsonPath("$[*].code").value(not(hasItem(secondOpen))));

        mockMvc.perform(get("/api/projects").with(TestUsers.session(qa)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].bugCount").value(2))
                .andExpect(jsonPath("$[0].testCaseCount").value(1))
                .andExpect(jsonPath("$[0].activeMemberCount").value(1));
    }

    @Test
    void statusChangeUpdatesProjectDashboardCounters() throws Exception {
        User admin = TestUsers.persist(userRepository, passwordEncoder, "ADMIN");
        Project project = persistProject(admin, "Counters");
        String code = uniqueBugCode();
        createBug(admin, code, project.getId());

        mockMvc.perform(get("/api/dashboard").param("projectCode", project.getCode())
                        .with(TestUsers.session(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stats.openCount").value(1))
                .andExpect(jsonPath("$.stats.inProgressCount").value(0));

        patchStatus(admin, code, "IN_PROGRESS");

        mockMvc.perform(get("/api/dashboard").param("projectCode", project.getCode())
                        .with(TestUsers.session(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stats.openCount").value(0))
                .andExpect(jsonPath("$.stats.inProgressCount").value(1));
    }

    @Test
    void adminDashboardCountsBugsByStatusWithoutMissingZeroCategories() throws Exception {
        User admin = TestUsers.persist(userRepository, passwordEncoder, "ADMIN");
        Project project = persistProject(admin, "Admin stats");
        createBug(admin, uniqueBugCode(), project.getId());
        String inProgress = uniqueBugCode();
        createBug(admin, inProgress, project.getId());
        patchStatus(admin, inProgress, "IN_PROGRESS");

        mockMvc.perform(get("/api/dashboard").with(TestUsers.session(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ADMIN"))
                .andExpect(jsonPath("$.stats.bugCount").value(greaterThanOrEqualTo(2)))
                .andExpect(jsonPath("$.stats.openCount").value(greaterThanOrEqualTo(1)))
                .andExpect(jsonPath("$.stats.inProgressCount").value(greaterThanOrEqualTo(1)))
                .andExpect(jsonPath("$.stats.fixedCount").value(greaterThanOrEqualTo(0)))
                .andExpect(jsonPath("$.stats.readyForQaCount").value(greaterThanOrEqualTo(0)))
                .andExpect(jsonPath("$.stats.reopenedCount").value(greaterThanOrEqualTo(0)))
                .andExpect(jsonPath("$.stats.verifiedCount").value(greaterThanOrEqualTo(0)))
                .andExpect(jsonPath("$.stats.closedCount").value(greaterThanOrEqualTo(0)));
    }

    @Test
    void dashboardRecentActivityReturnsAtMostEightNewestEvents() throws Exception {
        User admin = TestUsers.persist(userRepository, passwordEncoder, "ADMIN");
        Project project = persistProject(admin, "History window");
        for (int index = 0; index < 9; index++) {
            createBug(admin, uniqueBugCode(), project.getId());
        }

        mockMvc.perform(get("/api/dashboard").param("projectCode", project.getCode())
                        .with(TestUsers.session(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recentActivity.length()").value(8));
    }

    private void createBug(User actor, String code, Long projectId) throws Exception {
        mockMvc.perform(post("/api/bugs").with(TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "code": "%s",
                                  "title": "Workspace bug",
                                  "projectId": %d,
                                  "priority": "HIGH",
                                  "severity": "MAJOR"
                                }
                                """.formatted(code, projectId)))
                .andExpect(status().isCreated());
    }

    private void patchStatus(User actor, String code, String status) throws Exception {
        mockMvc.perform(patch("/api/bugs/" + code + "/status").with(TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"%s"}
                                """.formatted(status)))
                .andExpect(status().isOk());
    }

    private Project persistProject(User owner, String name) {
        Project project = new Project();
        project.setCode("PRJ-" + uniqueSuffix());
        project.setName(name);
        project.setDescription("");
        project.setStatus("ACTIVE");
        project.setOwner(owner);
        return projectRepository.saveAndFlush(project);
    }

    private void persistMembership(Project project, User user, String status, User invitedBy) {
        ProjectMembership membership = new ProjectMembership();
        membership.setProject(project);
        membership.setUser(user);
        membership.setInvitedBy(invitedBy);
        membership.setStatus(status);
        membershipRepository.saveAndFlush(membership);
    }

    private void persistTestCase(Project project, User author) {
        TestCase testCase = new TestCase();
        testCase.setCode("TC-" + uniqueSuffix());
        testCase.setTitle("Workspace case");
        testCase.setDescription("");
        testCase.setPreconditions("");
        testCase.setExpectedResult("Expected");
        testCase.setPriority("MEDIUM");
        testCase.setStatus("DRAFT");
        testCase.setProject(project);
        testCase.setAuthor(author);
        testCaseRepository.saveAndFlush(testCase);
    }

    private static String uniqueBugCode() {
        return "BUG-WS-" + uniqueSuffix();
    }

    private static String uniqueSuffix() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }
}
