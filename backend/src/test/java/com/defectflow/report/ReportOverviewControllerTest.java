package com.defectflow.report;

import com.defectflow.project.Project;
import com.defectflow.project.ProjectMembership;
import com.defectflow.project.repository.ProjectMembershipRepository;
import com.defectflow.project.repository.ProjectRepository;
import com.defectflow.support.TestUsers;
import com.defectflow.user.User;
import com.defectflow.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.lessThanOrEqualTo;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ReportOverviewControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ProjectRepository projectRepository;

    @Autowired
    private ProjectMembershipRepository membershipRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private User admin;

    @BeforeEach
    void persistAdmin() {
        admin = TestUsers.persist(userRepository, passwordEncoder, "ADMIN");
    }

    @Test
    void missingProjectCodeAndInvalidPeriodAreRejected() throws Exception {
        mockMvc.perform(get("/api/reports/overview").with(TestUsers.session(admin)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Project code is required."));
        Project project = persistOwnedProject(admin);
        mockMvc.perform(get("/api/reports/overview")
                        .param("projectCode", project.getCode())
                        .param("period", "year")
                        .with(TestUsers.session(admin)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Period must be 7d, 30d, or 90d."));
    }

    @Test
    void emptyProjectReturnsZerosAndNullPassRate() throws Exception {
        Project project = persistOwnedProject(admin);

        mockMvc.perform(get("/api/reports/overview")
                        .param("projectCode", project.getCode())
                        .param("period", "30d")
                        .with(TestUsers.session(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.project.code").value(project.getCode()))
                .andExpect(jsonPath("$.period.code").value("30d"))
                .andExpect(jsonPath("$.period.bucket").value("DAY"))
                .andExpect(jsonPath("$.summary.totalBugs").value(0))
                .andExpect(jsonPath("$.summary.openBugs").value(0))
                .andExpect(jsonPath("$.summary.totalTestCases").value(0))
                .andExpect(jsonPath("$.summary.totalTestSuites").value(0))
                .andExpect(jsonPath("$.summary.totalTestRuns").value(0))
                .andExpect(jsonPath("$.summary.totalReleases").value(0))
                .andExpect(jsonPath("$.testing.metrics.passRatePercent").value(nullValue()))
                .andExpect(jsonPath("$.trends.bugsCreated.length()").value(30))
                .andExpect(jsonPath("$.trends.testRunsCreated.length()").value(30))
                .andExpect(jsonPath("$.releases.items.length()").value(0));
    }

    @Test
    void periodLengthsMatchSelectedWindows() throws Exception {
        Project project = persistOwnedProject(admin);
        mockMvc.perform(get("/api/reports/overview")
                        .param("projectCode", project.getCode())
                        .param("period", "7d")
                        .with(TestUsers.session(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.trends.bugsCreated.length()").value(7));
        mockMvc.perform(get("/api/reports/overview")
                        .param("projectCode", project.getCode())
                        .param("period", "90d")
                        .with(TestUsers.session(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.period.bucket").value("WEEK"))
                .andExpect(jsonPath("$.trends.bugsCreated.length()").value(greaterThanOrEqualTo(13)))
                .andExpect(jsonPath("$.trends.bugsCreated.length()").value(lessThanOrEqualTo(15)));
    }

    @Test
    void overviewCountsBugsTestsReleasesAndExcludesOtherProjects() throws Exception {
        Project project = persistOwnedProject(admin);
        Project other = persistOwnedProject(admin);
        User assignee = TestUsers.persist(userRepository, passwordEncoder, "DEVELOPER");
        persistMembership(project, assignee, "ACTIVE", admin);

        createBug(project.getId(), admin.getId(), assignee.getId(), "HIGH", "MAJOR");
        String closedCode = createBug(project.getId(), admin.getId(), null, "LOW", "MINOR");
        closeBug(closedCode);
        createBug(other.getId(), admin.getId(), null, "CRITICAL", "BLOCKER");

        long caseId = createCase(uniqueCaseCode(), project.getId());
        String suiteCode = createSuite(project.getId(), caseId);
        String releaseCode = createRelease(project.getId());
        String passedRun = createLinkedRun("Passed", suiteCode, releaseCode);
        setResultStatus(passedRun, "PASS");
        completeRun(passedRun);
        String cancelledRun = createLinkedRun("Dropped", suiteCode, releaseCode);
        cancelRun(cancelledRun);
        createRelease(other.getId());

        mockMvc.perform(get("/api/reports/overview")
                        .param("projectCode", project.getCode())
                        .param("period", "7d")
                        .with(TestUsers.session(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.totalBugs").value(2))
                .andExpect(jsonPath("$.summary.openBugs").value(1))
                .andExpect(jsonPath("$.summary.totalTestCases").value(1))
                .andExpect(jsonPath("$.summary.totalTestSuites").value(1))
                .andExpect(jsonPath("$.summary.totalTestRuns").value(2))
                .andExpect(jsonPath("$.summary.totalReleases").value(1))
                .andExpect(jsonPath("$.bugs.unassigned").value(1))
                .andExpect(jsonPath("$.bugs.byStatus[0].key").value("OPEN"))
                .andExpect(jsonPath("$.bugs.byStatus[0].count").value(1))
                .andExpect(jsonPath("$.bugs.byStatus[6].key").value("CLOSED"))
                .andExpect(jsonPath("$.bugs.byStatus[6].count").value(1))
                .andExpect(jsonPath("$.bugs.byPriority[0].count").value(1))
                .andExpect(jsonPath("$.bugs.byPriority[2].count").value(1))
                .andExpect(jsonPath("$.testing.runs.completedRuns").value(1))
                .andExpect(jsonPath("$.testing.runs.cancelledRuns").value(1))
                .andExpect(jsonPath("$.testing.results.passed").value(1))
                .andExpect(jsonPath("$.testing.results.notRun").value(0))
                .andExpect(jsonPath("$.testing.metrics.totalExecuted").value(1))
                .andExpect(jsonPath("$.testing.metrics.passRatePercent").value(100))
                .andExpect(jsonPath("$.releases.byStatus[0].key").value("PLANNED"))
                .andExpect(jsonPath("$.releases.byStatus[0].count").value(1))
                .andExpect(jsonPath("$.releases.byQualityGate[0].key").value("PASSED"))
                .andExpect(jsonPath("$.releases.byQualityGate[0].count").value(1))
                .andExpect(jsonPath("$.releases.items[0].releaseCode").value(releaseCode))
                .andExpect(jsonPath("$.releases.items[0].qualityGateStatus").value("PASSED"))
                .andExpect(jsonPath("$.releases.items[0].passRatePercent").value(100))
                .andExpect(jsonPath("$.trends.bugsCreated[-1].count").value(greaterThanOrEqualTo(2)))
                .andExpect(jsonPath("$.trends.testRunsCreated[-1].count").value(greaterThanOrEqualTo(2)));
    }

    @Test
    void accessFollowsProjectVisibility() throws Exception {
        User manager = TestUsers.persist(userRepository, passwordEncoder, "PROJECT_MANAGER");
        User otherManager = TestUsers.persist(userRepository, passwordEncoder, "PROJECT_MANAGER");
        User qa = TestUsers.persist(userRepository, passwordEncoder, "QA");
        User developer = TestUsers.persist(userRepository, passwordEncoder, "DEVELOPER");
        User outsider = TestUsers.persist(userRepository, passwordEncoder, "QA");
        Project owned = persistOwnedProject(manager);
        persistMembership(owned, qa, "ACTIVE", manager);
        persistMembership(owned, developer, "ACTIVE", manager);

        mockMvc.perform(get("/api/reports/overview").param("projectCode", owned.getCode())
                        .with(TestUsers.session(admin)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/reports/overview").param("projectCode", owned.getCode())
                        .with(TestUsers.session(manager)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/reports/overview").param("projectCode", owned.getCode())
                        .with(TestUsers.session(qa)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/reports/overview").param("projectCode", owned.getCode())
                        .with(TestUsers.session(developer)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/reports/overview").param("projectCode", owned.getCode())
                        .with(TestUsers.session(otherManager)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/reports/overview").param("projectCode", owned.getCode())
                        .with(TestUsers.session(outsider)))
                .andExpect(status().isForbidden());
    }

    private String createBug(Long projectId, Long reporterId, Long assigneeId, String priority, String severity)
            throws Exception {
        String assigneeJson = assigneeId == null ? "" : ", \"assigneeId\": " + assigneeId;
        MvcResult created = mockMvc.perform(post("/api/bugs").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Report bug",
                                  "projectId": %d,
                                  "reporterId": %d,
                                  "priority": "%s",
                                  "severity": "%s"
                                  %s
                                }
                                """.formatted(projectId, reporterId, priority, severity, assigneeJson)))
                .andExpect(status().isCreated())
                .andReturn();
        return readCode(created);
    }

    private void closeBug(String code) throws Exception {
        mockMvc.perform(patch("/api/bugs/" + code + "/status").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"IN_PROGRESS\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(patch("/api/bugs/" + code + "/status").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"FIXED\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(patch("/api/bugs/" + code + "/status").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"READY_FOR_QA\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(patch("/api/bugs/" + code + "/status").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"VERIFIED\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(patch("/api/bugs/" + code + "/status").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"CLOSED\"}"))
                .andExpect(status().isOk());
    }

    private String createRelease(Long projectId) throws Exception {
        MvcResult created = mockMvc.perform(post("/api/releases").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "version": "%s",
                                  "name": "Report cut",
                                  "description": "",
                                  "projectId": %d,
                                  "targetDate": "2026-11-01"
                                }
                                """.formatted("r." + uniqueSuffix().substring(0, 8), projectId)))
                .andExpect(status().isCreated())
                .andReturn();
        return readCode(created);
    }

    private String createLinkedRun(String name, String suiteCode, String releaseCode) throws Exception {
        MvcResult created = mockMvc.perform(post("/api/test-runs").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"%s","suiteCode":"%s","releaseCode":"%s"}
                                """.formatted(name, suiteCode, releaseCode)))
                .andExpect(status().isCreated())
                .andReturn();
        return readCode(created);
    }

    private void setResultStatus(String runCode, String status) throws Exception {
        Long resultId = resultIdAt(runCode, 0);
        mockMvc.perform(patch("/api/test-runs/" + runCode + "/results/" + resultId)
                        .with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"%s","actualResult":"noted","comment":""}
                                """.formatted(status)))
                .andExpect(status().isOk());
    }

    private void completeRun(String runCode) throws Exception {
        mockMvc.perform(patch("/api/test-runs/" + runCode + "/status").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"COMPLETED\"}"))
                .andExpect(status().isOk());
    }

    private void cancelRun(String runCode) throws Exception {
        mockMvc.perform(patch("/api/test-runs/" + runCode + "/status").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"CANCELLED\"}"))
                .andExpect(status().isOk());
    }

    private String createSuite(Long projectId, long caseId) throws Exception {
        MvcResult created = mockMvc.perform(post("/api/test-suites").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Report suite","projectId":%d,"testCaseIds":[%d]}
                                """.formatted(projectId, caseId)))
                .andExpect(status().isCreated())
                .andReturn();
        return readCode(created);
    }

    private long createCase(String code, Long projectId) throws Exception {
        MvcResult created = mockMvc.perform(post("/api/test-cases").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "code": "%s",
                                  "title": "Report case",
                                  "expectedResult": "Works",
                                  "priority": "MEDIUM",
                                  "projectId": %d,
                                  "steps": [
                                    {"stepNumber": 1, "action": "Open", "expectedResult": "Shown"}
                                  ]
                                }
                                """.formatted(code, projectId)))
                .andExpect(status().isCreated())
                .andReturn();
        Matcher matcher = Pattern.compile("\"id\"\\s*:\\s*(\\d+)").matcher(created.getResponse().getContentAsString());
        if (!matcher.find()) {
            throw new IllegalStateException("Missing case id");
        }
        return Long.parseLong(matcher.group(1));
    }

    private Long resultIdAt(String runCode, int index) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/test-runs/" + runCode).with(TestUsers.session(admin)))
                .andExpect(status().isOk())
                .andReturn();
        String json = result.getResponse().getContentAsString();
        Matcher matcher = Pattern.compile("\"id\"\\s*:\\s*(\\d+)").matcher(json.substring(json.indexOf("\"results\"")));
        for (int i = 0; i <= index; i++) {
            if (!matcher.find()) {
                throw new IllegalStateException("Missing result id");
            }
        }
        return Long.parseLong(matcher.group(1));
    }

    private static String readCode(MvcResult result) throws Exception {
        Matcher matcher = Pattern.compile("\"code\"\\s*:\\s*\"([^\"]+)\"").matcher(result.getResponse().getContentAsString());
        if (!matcher.find()) {
            throw new IllegalStateException("Missing code");
        }
        return matcher.group(1);
    }

    private Project persistOwnedProject(User owner) {
        Project project = new Project();
        project.setCode("PRJ-" + uniqueSuffix());
        project.setName("Report project");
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

    private static String uniqueCaseCode() {
        return "TC-R-" + uniqueSuffix();
    }

    private static String uniqueSuffix() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }
}
