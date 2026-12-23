package com.defectflow.testcase;

import com.defectflow.bug.Bug;
import com.defectflow.bug.repository.BugRepository;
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

import static org.hamcrest.Matchers.greaterThanOrEqualTo;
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
class TestCaseControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ProjectRepository projectRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private BugRepository bugRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private User actor;

    @BeforeEach
    void authenticateAdmin() {
        actor = TestUsers.persist(userRepository, passwordEncoder, "ADMIN");
    }

    @Test
    void listTestCasesReturns200() throws Exception {
        mockMvc.perform(get("/api/test-cases").with(com.defectflow.support.TestUsers.session(actor)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$.length()").value(greaterThanOrEqualTo(0)));
    }

    @Test
    void createAndGetTestCaseWithOrderedSteps() throws Exception {
        Project project = persistProject();
        User author = persistUser();
        String code = uniqueCode();

        MvcResult created = mockMvc.perform(post("/api/test-cases").with(com.defectflow.support.TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody(code, project.getId(), author.getId(), null)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.title").value("Login form validation"))
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.projectId").value(project.getId()))
                .andExpect(jsonPath("$.authorId").value(actor.getId()))
                .andExpect(jsonPath("$.authorName").value(actor.getFullName()))
                .andExpect(jsonPath("$.relatedBugId").value(nullValue()))
                .andExpect(jsonPath("$.steps.length()").value(2))
                .andExpect(jsonPath("$.steps[0].stepNumber").value(1))
                .andExpect(jsonPath("$.steps[0].action").value("Open the login page"))
                .andExpect(jsonPath("$.steps[1].stepNumber").value(2))
                .andExpect(jsonPath("$.steps[1].action").value("Submit an empty form"))
                .andExpect(jsonPath("$.createdAt").isNotEmpty())
                .andReturn();

        String location = created.getResponse().getHeader("Location");
        mockMvc.perform(get(location).with(com.defectflow.support.TestUsers.session(actor)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.steps[0].stepNumber").value(1))
                .andExpect(jsonPath("$.steps[1].stepNumber").value(2));
    }

    @Test
    void updateReplacesStepsAndKeepsStatus() throws Exception {
        Project project = persistProject();
        User author = persistUser();
        Bug relatedBug = persistBug(project, author);
        String code = uniqueCode();
        createTestCase(code, project.getId(), author.getId());

        mockMvc.perform(put("/api/test-cases/" + code).with(com.defectflow.support.TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Updated login validation",
                                  "description": "Updated description",
                                  "preconditions": "User exists",
                                  "expectedResult": "Errors are shown",
                                  "priority": "HIGH",
                                  "projectId": %d,
                                  "relatedBugId": %d,
                                  "steps": [
                                    {"stepNumber": 1, "action": "Only remaining step", "expectedResult": "Still works"}
                                  ]
                                }
                                """.formatted(project.getId(), relatedBug.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.title").value("Updated login validation"))
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.authorId").value(actor.getId()))
                .andExpect(jsonPath("$.relatedBugId").value(relatedBug.getId()))
                .andExpect(jsonPath("$.steps.length()").value(1))
                .andExpect(jsonPath("$.steps[0].action").value("Only remaining step"));
    }

    @Test
    void invalidTitleReturns400() throws Exception {
        Project project = persistProject();
        User author = persistUser();

        mockMvc.perform(post("/api/test-cases").with(com.defectflow.support.TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "   ",
                                  "expectedResult": "Shown",
                                  "priority": "LOW",
                                  "projectId": %d,
                                  "authorId": %d,
                                  "steps": []
                                }
                                """.formatted(project.getId(), author.getId())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Test case title is required."));
    }

    @Test
    void blankStepActionReturns400() throws Exception {
        Project project = persistProject();
        User author = persistUser();

        mockMvc.perform(post("/api/test-cases").with(com.defectflow.support.TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Has a blank step",
                                  "expectedResult": "Shown",
                                  "priority": "LOW",
                                  "projectId": %d,
                                  "authorId": %d,
                                  "steps": [
                                    {"stepNumber": 1, "action": "   ", "expectedResult": "Nothing"}
                                  ]
                                }
                                """.formatted(project.getId(), author.getId())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Step action is required."));
    }

    @Test
    void missingProjectOrRelatedBugReturns404() throws Exception {
        Project project = persistProject();
        User author = persistUser();

        mockMvc.perform(post("/api/test-cases").with(com.defectflow.support.TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Missing project",
                                  "expectedResult": "Shown",
                                  "priority": "LOW",
                                  "projectId": %d,
                                  "authorId": %d,
                                  "steps": []
                                }
                                """.formatted(Long.MAX_VALUE, author.getId())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Project was not found."));

        mockMvc.perform(post("/api/test-cases").with(com.defectflow.support.TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Missing related bug",
                                  "expectedResult": "Shown",
                                  "priority": "LOW",
                                  "projectId": %d,
                                  "authorId": %d,
                                  "relatedBugId": %d,
                                  "steps": []
                                }
                                """.formatted(project.getId(), author.getId(), Long.MAX_VALUE)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Related bug was not found."));
    }

    @Test
    void unknownTestCaseReturns404() throws Exception {
        mockMvc.perform(get("/api/test-cases/TC-MISSING-" + uniqueSuffix()).with(com.defectflow.support.TestUsers.session(actor)))
                .andExpect(status().isNotFound());
    }

    @Test
    void deleteRemovesTestCaseAndSteps() throws Exception {
        Project project = persistProject();
        User author = persistUser();
        String code = uniqueCode();
        createTestCase(code, project.getId(), author.getId());

        mockMvc.perform(get("/api/test-cases/" + code).with(com.defectflow.support.TestUsers.session(actor)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.steps.length()").value(2));

        mockMvc.perform(delete("/api/test-cases/" + code).with(com.defectflow.support.TestUsers.session(actor)))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/test-cases/" + code).with(com.defectflow.support.TestUsers.session(actor)))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/test-cases/" + code).with(com.defectflow.support.TestUsers.session(actor)))
                .andExpect(status().isNotFound());
    }

    @Test
    void allowedStatusTransitionSucceeds() throws Exception {
        Project project = persistProject();
        User author = persistUser();
        String code = uniqueCode();
        createTestCase(code, project.getId(), author.getId());

        mockMvc.perform(patch("/api/test-cases/" + code + "/status").with(com.defectflow.support.TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"READY"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("READY"))
                .andExpect(jsonPath("$.code").value(code));
    }

    @Test
    void invalidStatusTransitionReturns400() throws Exception {
        Project project = persistProject();
        User author = persistUser();
        String code = uniqueCode();
        createTestCase(code, project.getId(), author.getId());

        mockMvc.perform(patch("/api/test-cases/" + code + "/status").with(com.defectflow.support.TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"ARCHIVED"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("This status change is not allowed for the current test case state."));
    }

    private void createTestCase(String code, Long projectId, Long authorId) throws Exception {
        mockMvc.perform(post("/api/test-cases").with(com.defectflow.support.TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody(code, projectId, authorId, null)))
                .andExpect(status().isCreated());
    }

    private static String createBody(String code, Long projectId, Long authorId, Long relatedBugId) {
        String related = relatedBugId == null ? "null" : relatedBugId.toString();
        return """
                {
                  "code": "%s",
                  "title": "Login form validation",
                  "description": "Checks empty login validation",
                  "preconditions": "Application is running",
                  "expectedResult": "Validation errors are displayed",
                  "priority": "MEDIUM",
                  "projectId": %d,
                  "authorId": %d,
                  "relatedBugId": %s,
                  "steps": [
                    {"stepNumber": 1, "action": "Open the login page", "expectedResult": "Login form is visible"},
                    {"stepNumber": 2, "action": "Submit an empty form", "expectedResult": "Required-field errors appear"}
                  ]
                }
                """.formatted(code, projectId, authorId, related);
    }

    private Project persistProject() {
        Project project = new Project();
        project.setCode("PRJ-" + uniqueSuffix());
        project.setName("Test Case API Project");
        project.setDescription("");
        project.setStatus("ACTIVE");
        return projectRepository.saveAndFlush(project);
    }

    private User persistUser() {
        String suffix = uniqueSuffix();
        User user = new User();
        user.setCode("USR-" + suffix);
        user.setUsername("tcapi_" + suffix);
        user.setFullName("Test Case API User");
        user.setEmail("tcapi_" + suffix + "@example.test");
        user.setPasswordHash("test-hash-not-a-password");
        user.setRole("QA");
        user.setStatus("ACTIVE");
        return userRepository.saveAndFlush(user);
    }

    private Bug persistBug(Project project, User reporter) {
        Bug bug = new Bug();
        bug.setCode("BUG-TC-" + uniqueSuffix());
        bug.setTitle("Related bug");
        bug.setDescription("");
        bug.setEnvironment("");
        bug.setStatus("OPEN");
        bug.setPriority("MEDIUM");
        bug.setSeverity("MAJOR");
        bug.setProject(project);
        bug.setReporter(reporter);
        return bugRepository.saveAndFlush(bug);
    }

    private static String uniqueCode() {
        return "TC-API-" + uniqueSuffix();
    }

    private static String uniqueSuffix() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }
}
