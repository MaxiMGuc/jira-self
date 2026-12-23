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

import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ReleaseQualityControllerTest {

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
    void emptyReleaseReturnsZeroCountsAndNullPassRate() throws Exception {
        Project project = persistOwnedProject(admin);
        String releaseCode = createRelease(project.getId());

        mockMvc.perform(get("/api/releases/" + releaseCode + "/quality").with(TestUsers.session(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.releaseCode").value(releaseCode))
                .andExpect(jsonPath("$.runs.totalRuns").value(0))
                .andExpect(jsonPath("$.runs.inProgressRuns").value(0))
                .andExpect(jsonPath("$.runs.completedRuns").value(0))
                .andExpect(jsonPath("$.runs.cancelledRuns").value(0))
                .andExpect(jsonPath("$.results.totalResults").value(0))
                .andExpect(jsonPath("$.results.passed").value(0))
                .andExpect(jsonPath("$.results.failed").value(0))
                .andExpect(jsonPath("$.results.blocked").value(0))
                .andExpect(jsonPath("$.results.skipped").value(0))
                .andExpect(jsonPath("$.results.notRun").value(0))
                .andExpect(jsonPath("$.results.inProgress").value(0))
                .andExpect(jsonPath("$.metrics.passRatePercent").value(nullValue()))
                .andExpect(jsonPath("$.metrics.totalExecuted").value(0))
                .andExpect(jsonPath("$.metrics.remainingTests").value(0));
    }

    @Test
    void qualityCountsLinkedRunsAndEachResultAttempt() throws Exception {
        Project project = persistOwnedProject(admin);
        String releaseCode = createRelease(project.getId());
        long caseId = createCase(uniqueCaseCode(), project.getId());
        String suiteCode = createSuite(project.getId(), caseId);

        String passedRun = createLinkedRun("Passed cut", suiteCode, releaseCode);
        String failedRun = createLinkedRun("Failed cut", suiteCode, releaseCode);
        String openRun = createLinkedRun("Still open", suiteCode, releaseCode);
        String cancelledRun = createLinkedRun("Cancelled cut", suiteCode, releaseCode);
        createLinkedRun("Unfinished", suiteCode, releaseCode);
        createRunWithoutRelease(suiteCode);

        setResultStatus(passedRun, "PASS");
        completeRun(passedRun);
        setResultStatus(failedRun, "FAIL");
        completeRun(failedRun);
        setResultStatus(openRun, "IN_PROGRESS");
        cancelRun(cancelledRun);

        mockMvc.perform(get("/api/releases/" + releaseCode + "/quality").with(TestUsers.session(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.runs.totalRuns").value(5))
                .andExpect(jsonPath("$.runs.completedRuns").value(2))
                .andExpect(jsonPath("$.runs.inProgressRuns").value(2))
                .andExpect(jsonPath("$.runs.cancelledRuns").value(1))
                .andExpect(jsonPath("$.results.totalResults").value(4))
                .andExpect(jsonPath("$.results.passed").value(1))
                .andExpect(jsonPath("$.results.failed").value(1))
                .andExpect(jsonPath("$.results.blocked").value(0))
                .andExpect(jsonPath("$.results.skipped").value(0))
                .andExpect(jsonPath("$.results.inProgress").value(1))
                .andExpect(jsonPath("$.results.notRun").value(1))
                .andExpect(jsonPath("$.metrics.totalExecuted").value(2))
                .andExpect(jsonPath("$.metrics.remainingTests").value(2))
                .andExpect(jsonPath("$.metrics.passRatePercent").value(50));
    }

    @Test
    void qualityIncludesBlockedSkippedAndNullPassRateWhenNothingExecuted() throws Exception {
        Project project = persistOwnedProject(admin);
        String releaseCode = createRelease(project.getId());
        long firstCase = createCase(uniqueCaseCode(), project.getId());
        long secondCase = createCase(uniqueCaseCode(), project.getId());
        String suiteCode = createSuite(project.getId(), firstCase, secondCase);
        String mixedRun = createLinkedRun("Mixed", suiteCode, releaseCode);
        createLinkedRun("Pending", suiteCode, releaseCode);

        Long firstId = firstResultId(mixedRun);
        Long secondId = secondResultId(mixedRun);
        setResultStatus(mixedRun, firstId, "BLOCKED");
        setResultStatus(mixedRun, secondId, "SKIPPED");

        mockMvc.perform(get("/api/releases/" + releaseCode + "/quality").with(TestUsers.session(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.results.blocked").value(1))
                .andExpect(jsonPath("$.results.skipped").value(1))
                .andExpect(jsonPath("$.results.notRun").value(2))
                .andExpect(jsonPath("$.metrics.totalExecuted").value(2))
                .andExpect(jsonPath("$.metrics.passRatePercent").value(0));

        String emptyExecuted = createRelease(project.getId());
        createLinkedRun("Only pending", suiteCode, emptyExecuted);
        mockMvc.perform(get("/api/releases/" + emptyExecuted + "/quality").with(TestUsers.session(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.results.notRun").value(2))
                .andExpect(jsonPath("$.metrics.totalExecuted").value(0))
                .andExpect(jsonPath("$.metrics.passRatePercent").value(nullValue()));
    }

    @Test
    void outsiderCannotReadQualityForAnotherProject() throws Exception {
        User outsider = TestUsers.persist(userRepository, passwordEncoder, "QA");
        User member = TestUsers.persist(userRepository, passwordEncoder, "QA");
        Project project = persistOwnedProject(admin);
        persistMembership(project, member, "ACTIVE", admin);
        String releaseCode = createRelease(project.getId());

        mockMvc.perform(get("/api/releases/" + releaseCode + "/quality").with(TestUsers.session(member)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/releases/" + releaseCode + "/quality").with(TestUsers.session(outsider)))
                .andExpect(status().isForbidden());
    }

    private String createRelease(Long projectId) throws Exception {
        MvcResult created = mockMvc.perform(post("/api/releases").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "version": "%s",
                                  "name": "Quality cut",
                                  "description": "",
                                  "projectId": %d,
                                  "targetDate": "2026-09-01"
                                }
                                """.formatted("q." + uniqueSuffix().substring(0, 8), projectId)))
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

    private void createRunWithoutRelease(String suiteCode) throws Exception {
        mockMvc.perform(post("/api/test-runs").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Unlinked","suiteCode":"%s"}
                                """.formatted(suiteCode)))
                .andExpect(status().isCreated());
    }

    private void setResultStatus(String runCode, String status) throws Exception {
        setResultStatus(runCode, firstResultId(runCode), status);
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
                                {"name":"Quality suite","projectId":%d,"testCaseIds":[%s]}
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
                                  "title": "Quality case",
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

    private Long firstResultId(String runCode) throws Exception {
        return resultIdAt(runCode, 0);
    }

    private Long secondResultId(String runCode) throws Exception {
        return resultIdAt(runCode, 1);
    }

    private Long resultIdAt(String runCode, int index) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/test-runs/" + runCode).with(TestUsers.session(admin)))
                .andExpect(status().isOk())
                .andReturn();
        String json = result.getResponse().getContentAsString();
        int resultsAt = json.indexOf("\"results\"");
        if (resultsAt < 0) {
            throw new IllegalStateException("Missing results array");
        }
        Matcher matcher = Pattern.compile("\"id\"\\s*:\\s*(\\d+)").matcher(json.substring(resultsAt));
        for (int i = 0; i <= index; i++) {
            if (!matcher.find()) {
                throw new IllegalStateException("Missing result id at index " + i);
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
        project.setName("Quality project");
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
        return "TC-Q-" + uniqueSuffix();
    }

    private static String uniqueSuffix() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }
}
