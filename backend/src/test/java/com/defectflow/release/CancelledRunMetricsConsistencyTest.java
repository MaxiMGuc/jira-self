package com.defectflow.release;

import com.defectflow.project.Project;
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
class CancelledRunMetricsConsistencyTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ProjectRepository projectRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private User admin;

    @BeforeEach
    void persistAdmin() {
        admin = TestUsers.persist(userRepository, passwordEncoder, "ADMIN");
    }

    @Test
    void cancelledResultsAreExcludedEverywhereAndPassRateStaysConsistent() throws Exception {
        Project project = persistOwnedProject();
        String releaseCode = createRelease(project.getId());
        long caseId = createCase(project.getId());
        String suiteCode = createSuite(project.getId(), caseId);

        String passed = createLinkedRun("Kept pass", suiteCode, releaseCode);
        setResultStatus(passed, "PASS");
        completeRun(passed);

        String cancelledFail = createLinkedRun("Dropped fail", suiteCode, releaseCode);
        setResultStatus(cancelledFail, "FAIL");
        cancelRun(cancelledFail);

        String inProgress = createLinkedRun("Still open", suiteCode, releaseCode);
        setResultStatus(inProgress, "IN_PROGRESS");

        mockMvc.perform(get("/api/releases/" + releaseCode + "/quality").with(TestUsers.session(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.runs.totalRuns").value(3))
                .andExpect(jsonPath("$.runs.completedRuns").value(1))
                .andExpect(jsonPath("$.runs.inProgressRuns").value(1))
                .andExpect(jsonPath("$.runs.cancelledRuns").value(1))
                .andExpect(jsonPath("$.results.passed").value(1))
                .andExpect(jsonPath("$.results.failed").value(0))
                .andExpect(jsonPath("$.results.inProgress").value(1))
                .andExpect(jsonPath("$.metrics.totalExecuted").value(1))
                .andExpect(jsonPath("$.metrics.passRatePercent").value(100));

        mockMvc.perform(get("/api/releases/" + releaseCode + "/quality-gate").with(TestUsers.session(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.evaluation.cancelledRuns").value(1))
                .andExpect(jsonPath("$.evaluation.failed").value(0))
                .andExpect(jsonPath("$.evaluation.displayedPassRatePercent").value(100))
                .andExpect(jsonPath("$.evaluation.actualPassRate").value(100.0));

        mockMvc.perform(get("/api/reports/overview")
                        .param("projectCode", project.getCode())
                        .param("period", "30d")
                        .with(TestUsers.session(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.testing.runs.cancelledRuns").value(1))
                .andExpect(jsonPath("$.testing.runs.completedRuns").value(1))
                .andExpect(jsonPath("$.testing.results.failed").value(0))
                .andExpect(jsonPath("$.testing.results.passed").value(1))
                .andExpect(jsonPath("$.testing.metrics.passRatePercent").value(100))
                .andExpect(jsonPath("$.releases.items[0].passRatePercent").value(100));

        mockMvc.perform(get("/api/dashboard").param("projectCode", project.getCode())
                        .with(TestUsers.session(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stats.testRunCount").value(3))
                .andExpect(jsonPath("$.stats.cancelledRunCount").value(1))
                .andExpect(jsonPath("$.stats.completedRunCount").value(1))
                .andExpect(jsonPath("$.stats.inProgressRunCount").value(1))
                .andExpect(jsonPath("$.stats.passedResultCount").value(1))
                .andExpect(jsonPath("$.stats.failedResultCount").value(0))
                .andExpect(jsonPath("$.stats.passRatePercent").value(100));
    }

    @Test
    void skippedStaysInDenominatorAndEmptyExecutedIsNullEverywhere() throws Exception {
        Project project = persistOwnedProject();
        String releaseCode = createRelease(project.getId());
        long first = createCase(project.getId());
        long second = createCase(project.getId());
        String suiteCode = createSuite(project.getId(), first, second);
        String mixed = createLinkedRun("Mixed", suiteCode, releaseCode);
        setResultStatus(mixed, resultIdAt(mixed, 0), "PASS");
        setResultStatus(mixed, resultIdAt(mixed, 1), "SKIPPED");
        completeRun(mixed);

        mockMvc.perform(get("/api/releases/" + releaseCode + "/quality").with(TestUsers.session(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.results.skipped").value(1))
                .andExpect(jsonPath("$.metrics.totalExecuted").value(2))
                .andExpect(jsonPath("$.metrics.passRatePercent").value(50));

        mockMvc.perform(get("/api/reports/overview")
                        .param("projectCode", project.getCode())
                        .with(TestUsers.session(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.testing.results.skipped").value(1))
                .andExpect(jsonPath("$.testing.metrics.passRatePercent").value(50));

        mockMvc.perform(get("/api/dashboard").param("projectCode", project.getCode())
                        .with(TestUsers.session(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stats.skippedResultCount").value(1))
                .andExpect(jsonPath("$.stats.passRatePercent").value(50));

        Project emptyProject = persistOwnedProject();
        mockMvc.perform(get("/api/dashboard").param("projectCode", emptyProject.getCode())
                        .with(TestUsers.session(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stats.passRatePercent").value(nullValue()));
        mockMvc.perform(get("/api/reports/overview")
                        .param("projectCode", emptyProject.getCode())
                        .with(TestUsers.session(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.testing.metrics.passRatePercent").value(nullValue()));
    }

    @Test
    void qualityGateStillComparesExactPassRateNotRoundedPercent() throws Exception {
        Project project = persistOwnedProject();
        String releaseCode = createRelease(project.getId());
        long first = createCase(project.getId());
        long second = createCase(project.getId());
        long third = createCase(project.getId());
        String suiteCode = createSuite(project.getId(), first, second, third);
        String runCode = createLinkedRun("Exact", suiteCode, releaseCode);
        setResultStatus(runCode, resultIdAt(runCode, 0), "PASS");
        setResultStatus(runCode, resultIdAt(runCode, 1), "PASS");
        setResultStatus(runCode, resultIdAt(runCode, 2), "FAIL");
        completeRun(runCode);

        mockMvc.perform(put("/api/releases/" + releaseCode + "/quality-gate").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "minimumPassRatePercent": 67,
                                  "maximumFailed": 1,
                                  "maximumBlocked": 0,
                                  "maximumNotRun": 0,
                                  "maximumInProgressRuns": 0,
                                  "minimumCompletedRuns": 1
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.evaluation.status").value("FAILED"))
                .andExpect(jsonPath("$.evaluation.displayedPassRatePercent").value(67))
                .andExpect(jsonPath("$.evaluation.actualPassRate").value(closeTo(66.6666, 0.01)));
    }

    private Project persistOwnedProject() {
        Project project = new Project();
        project.setCode("PRJ-" + uniqueSuffix());
        project.setName("Metrics project");
        project.setDescription("");
        project.setStatus("ACTIVE");
        project.setOwner(admin);
        return projectRepository.saveAndFlush(project);
    }

    private String createRelease(Long projectId) throws Exception {
        MvcResult created = mockMvc.perform(post("/api/releases").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "version": "%s",
                                  "name": "Metrics cut",
                                  "description": "",
                                  "projectId": %d,
                                  "targetDate": "2026-09-01"
                                }
                                """.formatted("m." + uniqueSuffix().substring(0, 8), projectId)))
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
                                {"name":"Metrics suite","projectId":%d,"testCaseIds":[%s]}
                                """.formatted(projectId, ids)))
                .andExpect(status().isCreated())
                .andReturn();
        return readCode(created);
    }

    private long createCase(Long projectId) throws Exception {
        MvcResult created = mockMvc.perform(post("/api/test-cases").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "code": "%s",
                                  "title": "Metrics case",
                                  "expectedResult": "Works",
                                  "priority": "MEDIUM",
                                  "projectId": %d,
                                  "steps": [{"stepNumber": 1, "action": "Open", "expectedResult": "Shown"}]
                                }
                                """.formatted("TC-M-" + uniqueSuffix(), projectId)))
                .andExpect(status().isCreated())
                .andReturn();
        Matcher matcher = Pattern.compile("\"id\"\\s*:\\s*(\\d+)").matcher(created.getResponse().getContentAsString());
        if (!matcher.find()) {
            throw new IllegalStateException("Missing test case id");
        }
        return Long.parseLong(matcher.group(1));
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

    private static String readCode(MvcResult result) throws Exception {
        Matcher matcher = Pattern.compile("\"code\"\\s*:\\s*\"([^\"]+)\"").matcher(result.getResponse().getContentAsString());
        if (!matcher.find()) {
            throw new IllegalStateException("Missing code");
        }
        return matcher.group(1);
    }

    private static String uniqueSuffix() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }
}
