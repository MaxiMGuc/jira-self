package com.defectflow.release;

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

import static org.hamcrest.Matchers.closeTo;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ReleaseQualityGateControllerTest {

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
    void createReleaseSeedsDefaultGateAndNotEvaluatedStatus() throws Exception {
        Project project = persistOwnedProject(admin);
        String releaseCode = createRelease(project.getId());

        mockMvc.perform(get("/api/releases/" + releaseCode + "/quality-gate").with(TestUsers.session(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.releaseCode").value(releaseCode))
                .andExpect(jsonPath("$.settings.minimumPassRatePercent").value(95))
                .andExpect(jsonPath("$.settings.maximumFailed").value(0))
                .andExpect(jsonPath("$.settings.maximumBlocked").value(0))
                .andExpect(jsonPath("$.settings.maximumNotRun").value(0))
                .andExpect(jsonPath("$.settings.maximumInProgressRuns").value(0))
                .andExpect(jsonPath("$.settings.minimumCompletedRuns").value(1))
                .andExpect(jsonPath("$.evaluation.status").value("NOT_EVALUATED"))
                .andExpect(jsonPath("$.evaluation.reason").value(containsString("completed test run")))
                .andExpect(jsonPath("$.evaluation.actualPassRate").value(nullValue()))
                .andExpect(jsonPath("$.evaluation.completedRuns").value(0))
                .andExpect(jsonPath("$.evaluation.cancelledRuns").value(0));
    }

    @Test
    void updateSettingsValidatesBoundsAndReturnsFreshEvaluation() throws Exception {
        Project project = persistOwnedProject(admin);
        String releaseCode = createRelease(project.getId());

        mockMvc.perform(put("/api/releases/" + releaseCode + "/quality-gate").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(gateBody(101, 0, 0, 0, 0, 1)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Minimum pass rate must be between 0 and 100."));

        mockMvc.perform(put("/api/releases/" + releaseCode + "/quality-gate").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(gateBody(-1, 0, 0, 0, 0, 1)))
                .andExpect(status().isBadRequest());

        mockMvc.perform(put("/api/releases/" + releaseCode + "/quality-gate").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(gateBody(90, -1, 0, 0, 0, 1)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Maximum failed cannot be negative."));

        mockMvc.perform(put("/api/releases/" + releaseCode + "/quality-gate").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(gateBody(80, 2, 1, 3, 4, 0)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.settings.minimumPassRatePercent").value(80))
                .andExpect(jsonPath("$.settings.maximumFailed").value(2))
                .andExpect(jsonPath("$.settings.maximumBlocked").value(1))
                .andExpect(jsonPath("$.settings.maximumNotRun").value(3))
                .andExpect(jsonPath("$.settings.maximumInProgressRuns").value(4))
                .andExpect(jsonPath("$.settings.minimumCompletedRuns").value(0))
                .andExpect(jsonPath("$.evaluation.status").value("NOT_EVALUATED"));
    }

    @Test
    void gatePassesWhenCompletedRunMeetsDefaultThresholds() throws Exception {
        Project project = persistOwnedProject(admin);
        String releaseCode = createRelease(project.getId());
        long caseId = createCase(uniqueCaseCode(), project.getId());
        String suiteCode = createSuite(project.getId(), caseId);
        String runCode = createLinkedRun("Green", suiteCode, releaseCode);
        setResultStatus(runCode, "PASS");
        completeRun(runCode);

        mockMvc.perform(get("/api/releases/" + releaseCode + "/quality-gate").with(TestUsers.session(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.evaluation.status").value("PASSED"))
                .andExpect(jsonPath("$.evaluation.actualPassRate").value(100.0))
                .andExpect(jsonPath("$.evaluation.displayedPassRatePercent").value(100))
                .andExpect(jsonPath("$.evaluation.failed").value(0))
                .andExpect(jsonPath("$.evaluation.completedRuns").value(1))
                .andExpect(jsonPath("$.evaluation.criteria[0].result").value("PASSED"));
    }

    @Test
    void gateFailsWhenFailedResultsExceedMaximum() throws Exception {
        Project project = persistOwnedProject(admin);
        String releaseCode = createRelease(project.getId());
        long caseId = createCase(uniqueCaseCode(), project.getId());
        String suiteCode = createSuite(project.getId(), caseId);
        String runCode = createLinkedRun("Red", suiteCode, releaseCode);
        setResultStatus(runCode, "FAIL");
        completeRun(runCode);

        mockMvc.perform(get("/api/releases/" + releaseCode + "/quality-gate").with(TestUsers.session(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.evaluation.status").value("FAILED"))
                .andExpect(jsonPath("$.evaluation.failed").value(1))
                .andExpect(jsonPath("$.evaluation.actualPassRate").value(0.0))
                .andExpect(jsonPath("$.evaluation.criteria[1].code").value("MAXIMUM_FAILED"))
                .andExpect(jsonPath("$.evaluation.criteria[1].result").value("FAILED"));
    }

    @Test
    void cancelledRunsAreExcludedFromResultCounts() throws Exception {
        Project project = persistOwnedProject(admin);
        String releaseCode = createRelease(project.getId());
        long caseId = createCase(uniqueCaseCode(), project.getId());
        String suiteCode = createSuite(project.getId(), caseId);
        String cancelled = createLinkedRun("Dropped", suiteCode, releaseCode);
        cancelRun(cancelled);
        String kept = createLinkedRun("Kept", suiteCode, releaseCode);
        setResultStatus(kept, "PASS");
        completeRun(kept);

        mockMvc.perform(get("/api/releases/" + releaseCode + "/quality-gate").with(TestUsers.session(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.evaluation.status").value("PASSED"))
                .andExpect(jsonPath("$.evaluation.cancelledRuns").value(1))
                .andExpect(jsonPath("$.evaluation.notRun").value(0))
                .andExpect(jsonPath("$.evaluation.completedRuns").value(1));
    }

    @Test
    void exactPassRateIsUsedInsteadOfRoundedDisplayValue() throws Exception {
        Project project = persistOwnedProject(admin);
        String releaseCode = createRelease(project.getId());
        long first = createCase(uniqueCaseCode(), project.getId());
        long second = createCase(uniqueCaseCode(), project.getId());
        long third = createCase(uniqueCaseCode(), project.getId());
        String suiteCode = createSuite(project.getId(), first, second, third);
        String runCode = createLinkedRun("Mixed", suiteCode, releaseCode);
        Long firstId = resultIdAt(runCode, 0);
        Long secondId = resultIdAt(runCode, 1);
        Long thirdId = resultIdAt(runCode, 2);
        setResultStatus(runCode, firstId, "PASS");
        setResultStatus(runCode, secondId, "PASS");
        setResultStatus(runCode, thirdId, "FAIL");
        completeRun(runCode);

        mockMvc.perform(put("/api/releases/" + releaseCode + "/quality-gate").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(gateBody(67, 1, 0, 0, 0, 1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.evaluation.status").value("FAILED"))
                .andExpect(jsonPath("$.evaluation.displayedPassRatePercent").value(67))
                .andExpect(jsonPath("$.evaluation.actualPassRate").value(closeTo(66.6666, 0.01)))
                .andExpect(jsonPath("$.evaluation.criteria[0].result").value("FAILED"));

        mockMvc.perform(put("/api/releases/" + releaseCode + "/quality-gate").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(gateBody(66, 1, 0, 0, 0, 1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.evaluation.status").value("PASSED"));
    }

    @Test
    void outsiderCannotReadGateAndQaCannotChangeIt() throws Exception {
        User qa = TestUsers.persist(userRepository, passwordEncoder, "QA");
        User developer = TestUsers.persist(userRepository, passwordEncoder, "DEVELOPER");
        User outsider = TestUsers.persist(userRepository, passwordEncoder, "QA");
        Project project = persistOwnedProject(admin);
        persistMembership(project, qa, "ACTIVE", admin);
        persistMembership(project, developer, "ACTIVE", admin);
        String releaseCode = createRelease(project.getId());

        mockMvc.perform(get("/api/releases/" + releaseCode + "/quality-gate").with(TestUsers.session(qa)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/releases/" + releaseCode + "/quality-gate").with(TestUsers.session(developer)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/releases/" + releaseCode + "/quality-gate").with(TestUsers.session(outsider)))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/api/releases/" + releaseCode + "/quality-gate").with(TestUsers.session(qa))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(gateBody(90, 0, 0, 0, 0, 1)))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/releases/" + releaseCode + "/quality-gate").with(TestUsers.session(developer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(gateBody(90, 0, 0, 0, 0, 1)))
                .andExpect(status().isForbidden());
    }

    @Test
    void releasedIsBlockedUntilGatePasses() throws Exception {
        Project project = persistOwnedProject(admin);
        String releaseCode = createRelease(project.getId());
        startRelease(releaseCode);

        mockMvc.perform(patch("/api/releases/" + releaseCode + "/status").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"RELEASED\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message")
                        .value("This release cannot be marked released because the quality gate did not pass."))
                .andExpect(jsonPath("$.details[0]").value(containsString("completed test run")));

        long caseId = createCase(uniqueCaseCode(), project.getId());
        String suiteCode = createSuite(project.getId(), caseId);
        String failedRun = createLinkedRun("Failing", suiteCode, releaseCode);
        setResultStatus(failedRun, "FAIL");
        completeRun(failedRun);

        mockMvc.perform(patch("/api/releases/" + releaseCode + "/status").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"RELEASED\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.details[0]").value(containsString("criteria failed")));

        mockMvc.perform(put("/api/releases/" + releaseCode + "/quality-gate").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(gateBody(0, 1, 0, 0, 0, 1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.evaluation.status").value("PASSED"));

        mockMvc.perform(patch("/api/releases/" + releaseCode + "/status").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"RELEASED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RELEASED"))
                .andExpect(jsonPath("$.releasedAt").isNotEmpty());
    }

    private String createRelease(Long projectId) throws Exception {
        MvcResult created = mockMvc.perform(post("/api/releases").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "version": "%s",
                                  "name": "Gate cut",
                                  "description": "",
                                  "projectId": %d,
                                  "targetDate": "2026-10-01"
                                }
                                """.formatted("g." + uniqueSuffix().substring(0, 8), projectId)))
                .andExpect(status().isCreated())
                .andReturn();
        return readCode(created);
    }

    private void startRelease(String releaseCode) throws Exception {
        mockMvc.perform(patch("/api/releases/" + releaseCode + "/status").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"IN_PROGRESS\"}"))
                .andExpect(status().isOk());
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
        setResultStatus(runCode, resultIdAt(runCode, 0), status);
    }

    private void setResultStatus(String runCode, Long resultId, String status) throws Exception {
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

    private String createSuite(Long projectId, long... caseIds) throws Exception {
        StringBuilder ids = new StringBuilder();
        for (int i = 0; i < caseIds.length; i++) {
            if (i > 0) {
                ids.append(',');
            }
            ids.append(caseIds[i]);
        }
        MvcResult created = mockMvc.perform(post("/api/test-suites").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Gate suite","projectId":%d,"testCaseIds":[%s]}
                                """.formatted(projectId, ids)))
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
                                  "title": "Gate case",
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
        return firstLong(created.getResponse().getContentAsString(), "id");
    }

    private Long resultIdAt(String runCode, int index) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/test-runs/" + runCode).with(TestUsers.session(admin)))
                .andExpect(status().isOk())
                .andReturn();
        String json = result.getResponse().getContentAsString();
        int resultsAt = json.indexOf("\"results\"");
        Matcher matcher = Pattern.compile("\"id\"\\s*:\\s*(\\d+)").matcher(json.substring(resultsAt));
        for (int i = 0; i <= index; i++) {
            if (!matcher.find()) {
                throw new IllegalStateException("Missing result id at index " + i);
            }
        }
        return Long.parseLong(matcher.group(1));
    }

    private static String gateBody(
            int passRate,
            int failed,
            int blocked,
            int notRun,
            int inProgressRuns,
            int completedRuns
    ) {
        return """
                {
                  "minimumPassRatePercent": %d,
                  "maximumFailed": %d,
                  "maximumBlocked": %d,
                  "maximumNotRun": %d,
                  "maximumInProgressRuns": %d,
                  "minimumCompletedRuns": %d
                }
                """.formatted(passRate, failed, blocked, notRun, inProgressRuns, completedRuns);
    }

    private static String readCode(MvcResult result) throws Exception {
        Matcher matcher = Pattern.compile("\"code\"\\s*:\\s*\"([^\"]+)\"").matcher(result.getResponse().getContentAsString());
        if (!matcher.find()) {
            throw new IllegalStateException("Missing code");
        }
        return matcher.group(1);
    }

    private static long firstLong(String json, String field) {
        Matcher matcher = Pattern.compile("\"" + field + "\"\\s*:\\s*(\\d+)").matcher(json);
        if (!matcher.find()) {
            throw new IllegalStateException("Missing numeric field " + field);
        }
        return Long.parseLong(matcher.group(1));
    }

    private Project persistOwnedProject(User owner) {
        Project project = new Project();
        project.setCode("PRJ-" + uniqueSuffix());
        project.setName("Gate project");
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
        return "TC-G-" + uniqueSuffix();
    }

    private static String uniqueSuffix() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }
}
