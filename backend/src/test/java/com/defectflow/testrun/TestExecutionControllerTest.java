package com.defectflow.testrun;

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

import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class TestExecutionControllerTest {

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
    void suiteCrudAndSameProjectValidation() throws Exception {
        Project project = persistOwnedProject(admin);
        Project other = persistOwnedProject(admin);
        String caseCode = uniqueCaseCode();
        String secondCaseCode = uniqueCaseCode();
        long caseId = createCase(admin, caseCode, project.getId());
        long secondCaseId = createCase(admin, secondCaseCode, project.getId());
        long otherCaseId = createCase(admin, uniqueCaseCode(), other.getId());

        mockMvc.perform(post("/api/test-suites").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"","projectId":%d,"testCaseIds":[%d]}
                                """.formatted(project.getId(), caseId)))
                .andExpect(status().isBadRequest());

        MvcResult created = mockMvc.perform(post("/api/test-suites").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Login suite","description":"Core","projectId":%d,"testCaseIds":[%d,%d]}
                                """.formatted(project.getId(), caseId, secondCaseId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").isNotEmpty())
                .andExpect(jsonPath("$.testCaseIds[0]").value(caseCode))
                .andExpect(jsonPath("$.testCaseIds[1]").value(secondCaseCode))
                .andExpect(jsonPath("$.testCases.length()").value(2))
                .andReturn();
        String suiteCode = readCode(created);

        mockMvc.perform(post("/api/test-suites").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Duplicate suite","projectId":%d,"testCaseIds":[%d,%d]}
                                """.formatted(project.getId(), caseId, caseId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("A test case cannot appear twice in the same suite."));

        mockMvc.perform(put("/api/test-suites/" + suiteCode).with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Login suite","description":"Core","testCaseIds":[%d,%d]}
                                """.formatted(caseId, otherCaseId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("All test cases must belong to the suite project."));

        mockMvc.perform(get("/api/test-suites").param("projectCode", project.getCode())
                        .with(TestUsers.session(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].code").value(suiteCode))
                .andExpect(jsonPath("$[0].testCaseIds[0]").value(caseCode))
                .andExpect(jsonPath("$[0].testCaseIds[1]").value(secondCaseCode))
                .andExpect(jsonPath("$[0].testCases.length()").value(2))
                .andExpect(jsonPath("$[0].testCases[0].position").value(1))
                .andExpect(jsonPath("$[0].testCases[1].position").value(2));
    }

    @Test
    void runSnapshotsSurviveCaseEditsAndBlockEarlyComplete() throws Exception {
        Project project = persistOwnedProject(admin);
        String caseCode = uniqueCaseCode();
        String secondCaseCode = uniqueCaseCode();
        long caseId = createCase(admin, caseCode, project.getId());
        long secondCaseId = createCase(admin, secondCaseCode, project.getId());
        String suiteCode = createSuite(admin, project.getId(), caseId, secondCaseId);
        String runCode = createRun(admin, suiteCode);

        mockMvc.perform(put("/api/test-suites/" + suiteCode).with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Suite","description":"","testCaseIds":[]}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.testCaseIds.length()").value(0));

        mockMvc.perform(get("/api/test-runs/" + runCode).with(TestUsers.session(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalCount").value(2))
                .andExpect(jsonPath("$.results.length()").value(2))
                .andExpect(jsonPath("$.results[0].caseCode").value(caseCode))
                .andExpect(jsonPath("$.results[0].stepCount").value(2))
                .andExpect(jsonPath("$.results[1].caseCode").value(secondCaseCode))
                .andExpect(jsonPath("$.results[1].stepCount").value(2));

        mockMvc.perform(get("/api/test-runs/" + runCode).with(TestUsers.session(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.releaseCode").value(nullValue()))
                .andExpect(jsonPath("$.results.length()").value(2))
                .andExpect(jsonPath("$.results[0].caseTitle").value("Login form validation"))
                .andExpect(jsonPath("$.results[0].status").value("NOT_RUN"));

        mockMvc.perform(put("/api/test-cases/" + caseCode).with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Changed later",
                                  "description": "Edited",
                                  "preconditions": "New",
                                  "expectedResult": "New expected",
                                  "priority": "HIGH",
                                  "projectId": %d,
                                  "steps": [
                                    {"stepNumber": 1, "action": "New action", "expectedResult": "New expected"}
                                  ]
                                }
                                """.formatted(project.getId())))
                .andExpect(status().isOk());

        Long resultId = readResultId(runCode);
        mockMvc.perform(get("/api/test-runs/" + runCode + "/results/" + resultId).with(TestUsers.session(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.caseTitle").value("Login form validation"))
                .andExpect(jsonPath("$.steps[0].action").value("Open the login page"))
                .andExpect(jsonPath("$.steps.length()").value(2));

        mockMvc.perform(patch("/api/test-runs/" + runCode + "/status").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"COMPLETED\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void qaExecutesAndCompletesWhileDeveloperCannotChangeResults() throws Exception {
        User qa = TestUsers.persist(userRepository, passwordEncoder, "QA");
        User developer = TestUsers.persist(userRepository, passwordEncoder, "DEVELOPER");
        User outsider = TestUsers.persist(userRepository, passwordEncoder, "QA");
        Project project = persistOwnedProject(admin);
        persistMembership(project, qa, "ACTIVE", admin);
        persistMembership(project, developer, "ACTIVE", admin);
        String caseCode = uniqueCaseCode();
        long caseId = createCase(admin, caseCode, project.getId());
        String suiteCode = createSuite(qa, project.getId(), caseId);
        String runCode = createRun(qa, suiteCode);
        Long resultId = readResultId(runCode);
        Long stepId = readFirstStepId(runCode, resultId);

        mockMvc.perform(patch("/api/test-runs/" + runCode + "/results/" + resultId + "/steps/" + stepId)
                        .with(TestUsers.session(developer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"PASS\",\"actualResult\":\"ok\",\"comment\":\"\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/test-runs/" + runCode).with(TestUsers.session(outsider)))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/test-runs/" + runCode + "/results/" + resultId + "/steps/" + stepId)
                        .with(TestUsers.session(qa))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"PASS\",\"actualResult\":\"form visible\",\"comment\":\"\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.steps[0].status").value("PASS"));

        mockMvc.perform(patch("/api/test-runs/" + runCode + "/results/" + resultId)
                        .with(TestUsers.session(qa))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"PASS\",\"actualResult\":\"ok\",\"comment\":\"done\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PASS"));

        mockMvc.perform(patch("/api/test-runs/" + runCode + "/status").with(TestUsers.session(qa))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"COMPLETED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));

        mockMvc.perform(patch("/api/test-runs/" + runCode + "/results/" + resultId)
                        .with(TestUsers.session(qa))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"FAIL\",\"actualResult\":\"x\",\"comment\":\"\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void failedResultCreatesBugOnceAndPreservesHistory() throws Exception {
        Project project = persistOwnedProject(admin);
        long caseId = createCase(admin, uniqueCaseCode(), project.getId());
        String suiteCode = createSuite(admin, project.getId(), caseId);
        String runCode = createRun(admin, suiteCode);
        Long resultId = readResultId(runCode);

        mockMvc.perform(patch("/api/test-runs/" + runCode + "/results/" + resultId)
                        .with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"FAIL\",\"actualResult\":\"Broken login\",\"comment\":\"step 2\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/test-runs/" + runCode + "/results/" + resultId + "/bug")
                        .with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Login failed in run",
                                  "description": "From test execution",
                                  "priority": "HIGH",
                                  "severity": "MAJOR",
                                  "environment": "QA"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").isNotEmpty())
                .andExpect(jsonPath("$.title").value("Login failed in run"));

        mockMvc.perform(post("/api/test-runs/" + runCode + "/results/" + resultId + "/bug")
                        .with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Duplicate",
                                  "description": "no",
                                  "priority": "LOW",
                                  "severity": "MINOR",
                                  "environment": ""
                                }
                                """))
                .andExpect(status().isConflict());

        mockMvc.perform(get("/api/test-runs/" + runCode + "/results/" + resultId).with(TestUsers.session(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bugCode").value(not((String) null)));

        mockMvc.perform(delete("/api/test-suites/" + suiteCode).with(TestUsers.session(admin)))
                .andExpect(status().isConflict());
    }

    @Test
    void runLinksToOpenReleaseAndRejectsClosedOrMismatchedProject() throws Exception {
        Project project = persistOwnedProject(admin);
        Project other = persistOwnedProject(admin);
        long caseId = createCase(admin, uniqueCaseCode(), project.getId());
        long otherCaseId = createCase(admin, uniqueCaseCode(), other.getId());
        String suiteCode = createSuite(admin, project.getId(), caseId);
        String otherSuite = createSuite(admin, other.getId(), otherCaseId);
        String openRelease = createRelease(admin, project.getId(), "1.0." + uniqueSuffix().substring(0, 6), "PLANNED");
        String otherRelease = createRelease(admin, other.getId(), "9.0." + uniqueSuffix().substring(0, 6), "PLANNED");
        String closedRelease = createRelease(admin, project.getId(), "2.0." + uniqueSuffix().substring(0, 6), "PLANNED");

        mockMvc.perform(patch("/api/releases/" + closedRelease + "/status").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"IN_PROGRESS\"}"))
                .andExpect(status().isOk());
        String closingRun = createLinkedRun(admin, suiteCode, closedRelease);
        Long closingResult = readResultId(closingRun);
        mockMvc.perform(patch("/api/test-runs/" + closingRun + "/results/" + closingResult)
                        .with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"PASS\",\"actualResult\":\"ok\",\"comment\":\"\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(patch("/api/test-runs/" + closingRun + "/status").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"COMPLETED\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(patch("/api/releases/" + closedRelease + "/status").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"RELEASED\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/test-runs").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Unlinked","suiteCode":"%s"}
                                """.formatted(suiteCode)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.releaseCode").value(nullValue()));

        MvcResult linked = mockMvc.perform(post("/api/test-runs").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Release run","suiteCode":"%s","releaseCode":"%s"}
                                """.formatted(suiteCode, openRelease)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.releaseCode").value(openRelease))
                .andExpect(jsonPath("$.releaseVersion").isNotEmpty())
                .andExpect(jsonPath("$.releaseName").isNotEmpty())
                .andReturn();
        String linkedCode = readCode(linked);

        mockMvc.perform(get("/api/test-runs").param("releaseCode", openRelease).with(TestUsers.session(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].code").value(linkedCode))
                .andExpect(jsonPath("$.length()").value(1));

        mockMvc.perform(post("/api/test-runs").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Wrong project","suiteCode":"%s","releaseCode":"%s"}
                                """.formatted(otherSuite, openRelease)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("The release and test suite must belong to the same project."));

        mockMvc.perform(post("/api/test-runs").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Closed","suiteCode":"%s","releaseCode":"%s"}
                                """.formatted(suiteCode, closedRelease)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Test runs cannot be added to a released or cancelled release."));

        mockMvc.perform(get("/api/test-runs").param("releaseCode", otherRelease).with(TestUsers.session(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void releaseLinkedRunRespectsCreateAndViewAccess() throws Exception {
        User qa = TestUsers.persist(userRepository, passwordEncoder, "QA");
        User developer = TestUsers.persist(userRepository, passwordEncoder, "DEVELOPER");
        User outsider = TestUsers.persist(userRepository, passwordEncoder, "QA");
        Project project = persistOwnedProject(admin);
        persistMembership(project, qa, "ACTIVE", admin);
        persistMembership(project, developer, "ACTIVE", admin);
        long caseId = createCase(admin, uniqueCaseCode(), project.getId());
        String suiteCode = createSuite(admin, project.getId(), caseId);
        String releaseCode = createRelease(admin, project.getId(), "3.0." + uniqueSuffix().substring(0, 6), "IN_PROGRESS");

        mockMvc.perform(post("/api/test-runs").with(TestUsers.session(developer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Dev run","suiteCode":"%s","releaseCode":"%s"}
                                """.formatted(suiteCode, releaseCode)))
                .andExpect(status().isForbidden());

        MvcResult created = mockMvc.perform(post("/api/test-runs").with(TestUsers.session(qa))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"QA run","suiteCode":"%s","releaseCode":"%s"}
                                """.formatted(suiteCode, releaseCode)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.releaseCode").value(releaseCode))
                .andReturn();
        String runCode = readCode(created);

        mockMvc.perform(get("/api/test-runs/" + runCode).with(TestUsers.session(developer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.releaseCode").value(releaseCode));

        mockMvc.perform(get("/api/test-runs").param("releaseCode", releaseCode).with(TestUsers.session(outsider)))
                .andExpect(status().isForbidden());
    }

    private String createSuite(User actor, Long projectId, long caseId) throws Exception {
        MvcResult created = mockMvc.perform(post("/api/test-suites").with(TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Suite","projectId":%d,"testCaseIds":[%d]}
                                """.formatted(projectId, caseId)))
                .andExpect(status().isCreated())
                .andReturn();
        return readCode(created);
    }

        private String createSuite(User actor, Long projectId, long firstCaseId, long secondCaseId) throws Exception {
                MvcResult created = mockMvc.perform(post("/api/test-suites").with(TestUsers.session(actor))
                                                .contentType(MediaType.APPLICATION_JSON)
                                                .content("""
                                                                {"name":"Suite","projectId":%d,"testCaseIds":[%d,%d]}
                                                                """.formatted(projectId, firstCaseId, secondCaseId)))
                                .andExpect(status().isCreated())
                                .andExpect(jsonPath("$.testCases.length()").value(2))
                                .andReturn();
                return readCode(created);
        }

    private String createRelease(User actor, Long projectId, String version, String status) throws Exception {
        MvcResult created = mockMvc.perform(post("/api/releases").with(TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "version": "%s",
                                  "name": "Cut %s",
                                  "description": "",
                                  "projectId": %d,
                                  "targetDate": "2026-08-01"
                                }
                                """.formatted(version, version, projectId)))
                .andExpect(status().isCreated())
                .andReturn();
        String code = readCode(created);
        if ("IN_PROGRESS".equals(status)) {
            mockMvc.perform(patch("/api/releases/" + code + "/status").with(TestUsers.session(actor))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"status\":\"IN_PROGRESS\"}"))
                    .andExpect(status().isOk());
        }
        return code;
    }

    private String createLinkedRun(User actor, String suiteCode, String releaseCode) throws Exception {
        MvcResult created = mockMvc.perform(post("/api/test-runs").with(TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Closing run","suiteCode":"%s","releaseCode":"%s"}
                                """.formatted(suiteCode, releaseCode)))
                .andExpect(status().isCreated())
                .andReturn();
        return readCode(created);
    }

    private String createRun(User actor, String suiteCode) throws Exception {
        MvcResult created = mockMvc.perform(post("/api/test-runs").with(TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Sprint run","suiteCode":"%s"}
                                """.formatted(suiteCode)))
                .andExpect(status().isCreated())
                .andReturn();
        return readCode(created);
    }

    private long createCase(User actor, String code, Long projectId) throws Exception {
        MvcResult created = mockMvc.perform(post("/api/test-cases").with(TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "code": "%s",
                                  "title": "Login form validation",
                                  "expectedResult": "Validation errors are displayed",
                                  "priority": "MEDIUM",
                                  "projectId": %d,
                                  "steps": [
                                    {"stepNumber": 1, "action": "Open the login page", "expectedResult": "Login form is visible"},
                                    {"stepNumber": 2, "action": "Submit an empty form", "expectedResult": "Required-field errors appear"}
                                  ]
                                }
                                """.formatted(code, projectId)))
                .andExpect(status().isCreated())
                .andReturn();
        return firstLong(created.getResponse().getContentAsString(), "id");
    }

    private Long readResultId(String runCode) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/test-runs/" + runCode).with(TestUsers.session(admin)))
                .andExpect(status().isOk())
                .andReturn();
        return firstLongAfter(result.getResponse().getContentAsString(), "\"results\"");
    }

    private Long readFirstStepId(String runCode, Long resultId) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/test-runs/" + runCode + "/results/" + resultId)
                        .with(TestUsers.session(admin)))
                .andExpect(status().isOk())
                .andReturn();
        return firstLongAfter(result.getResponse().getContentAsString(), "\"steps\"");
    }

    private static String readCode(MvcResult result) throws Exception {
        return firstQuoted(result.getResponse().getContentAsString(), "code");
    }

    private static long firstLong(String json, String field) {
        Matcher matcher = Pattern.compile("\"" + field + "\"\\s*:\\s*(\\d+)").matcher(json);
        if (!matcher.find()) {
            throw new IllegalStateException("Missing numeric field " + field);
        }
        return Long.parseLong(matcher.group(1));
    }

    private static long firstLongAfter(String json, String marker) {
        int start = json.indexOf(marker);
        if (start < 0) {
            throw new IllegalStateException("Missing " + marker);
        }
        return firstLong(json.substring(start), "id");
    }

    private static String firstQuoted(String json, String field) {
        Matcher matcher = Pattern.compile("\"" + field + "\"\\s*:\\s*\"([^\"]+)\"").matcher(json);
        if (!matcher.find()) {
            throw new IllegalStateException("Missing text field " + field);
        }
        return matcher.group(1);
    }

    private Project persistOwnedProject(User owner) {
        Project project = new Project();
        project.setCode("PRJ-" + uniqueSuffix());
        project.setName("Execution project");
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
        return "TC-EX-" + uniqueSuffix();
    }

    private static String uniqueSuffix() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }
}
