package com.defectflow.bug;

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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class BugControllerTest {

    @Autowired
    private MockMvc mockMvc;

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
    }

    @Test
    void listBugsReturns200() throws Exception {
        mockMvc.perform(get("/api/bugs").with(com.defectflow.support.TestUsers.session(actor)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$.length()").value(greaterThanOrEqualTo(0)));
    }

    @Test
    void createAndGetBug() throws Exception {
        Project project = persistProject();
        User reporter = persistUser();
        String code = uniqueCode();

        MvcResult created = mockMvc.perform(post("/api/bugs").with(com.defectflow.support.TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "code": "%s",
                                  "title": "API test bug",
                                  "projectId": %d,
                                  "reporterId": %d,
                                  "priority": "HIGH",
                                  "severity": "MAJOR"
                                }
                                """.formatted(code, project.getId(), reporter.getId())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.title").value("API test bug"))
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.projectId").value(project.getId()))
                .andExpect(jsonPath("$.reporterId").value(actor.getId()))
                .andExpect(jsonPath("$.assigneeId").value(nullValue()))
                .andExpect(jsonPath("$.createdAt").isNotEmpty())
                .andExpect(jsonPath("$.updatedAt").isNotEmpty())
                .andReturn();

        String location = created.getResponse().getHeader("Location");

        mockMvc.perform(get(location).with(com.defectflow.support.TestUsers.session(actor)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.assigneeId").value(nullValue()));
    }

    @Test
    void unknownBugReturns404() throws Exception {
        mockMvc.perform(get("/api/bugs/BUG-MISSING-" + uniqueSuffix()).with(com.defectflow.support.TestUsers.session(actor)))
                .andExpect(status().isNotFound());
    }

    @Test
    void invalidTitleReturns400() throws Exception {
        Project project = persistProject();
        User reporter = persistUser();

        mockMvc.perform(post("/api/bugs").with(com.defectflow.support.TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "   ",
                                  "projectId": %d,
                                  "reporterId": %d,
                                  "priority": "LOW",
                                  "severity": "MINOR"
                                }
                                """.formatted(project.getId(), reporter.getId())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Bug title is required."));
    }

    @Test
    void missingProjectOrReporterReturns400() throws Exception {
        Project project = persistProject();
        User reporter = persistUser();

        mockMvc.perform(post("/api/bugs").with(com.defectflow.support.TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Missing project",
                                  "projectId": %d,
                                  "reporterId": %d,
                                  "priority": "LOW",
                                  "severity": "MINOR"
                                }
                                """.formatted(Long.MAX_VALUE, reporter.getId())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Project was not found."));

        // reporterId in the body is ignored; the signed-in user becomes the reporter.
    }

    @Test
    void invalidPriorityOrSeverityReturns400() throws Exception {
        Project project = persistProject();
        User reporter = persistUser();

        mockMvc.perform(post("/api/bugs").with(com.defectflow.support.TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Bad priority",
                                  "projectId": %d,
                                  "reporterId": %d,
                                  "priority": "URGENT",
                                  "severity": "MAJOR"
                                }
                                """.formatted(project.getId(), reporter.getId())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Bug priority must be LOW, MEDIUM, HIGH, or CRITICAL."));

        mockMvc.perform(post("/api/bugs").with(com.defectflow.support.TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Bad severity",
                                  "projectId": %d,
                                  "reporterId": %d,
                                  "priority": "HIGH",
                                  "severity": "CATASTROPHIC"
                                }
                                """.formatted(project.getId(), reporter.getId())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Bug severity must be MINOR, MAJOR, CRITICAL, or BLOCKER."));
    }

    @Test
    void duplicateBugCodeReturns409() throws Exception {
        Project project = persistProject();
        User reporter = persistUser();
        String code = uniqueCode();
        String body = """
                {
                  "code": "%s",
                  "title": "Original bug",
                  "projectId": %d,
                  "reporterId": %d,
                  "priority": "LOW",
                  "severity": "MINOR"
                }
                """.formatted(code, project.getId(), reporter.getId());

        mockMvc.perform(post("/api/bugs").with(com.defectflow.support.TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/bugs").with(com.defectflow.support.TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Bug code already exists."));
    }

    @Test
    void updateExistingBugReturns200() throws Exception {
        Project originalProject = persistProject();
        Project nextProject = persistProject();
        User reporter = persistUser();
        String code = uniqueCode();
        createBug(code, originalProject.getId(), reporter.getId());

        mockMvc.perform(put("/api/bugs/" + code).with(com.defectflow.support.TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Updated title",
                                  "description": "Updated description",
                                  "projectId": %d,
                                  "assigneeId": null,
                                  "priority": "LOW",
                                  "severity": "MINOR",
                                  "environment": "Staging"
                                }
                                """.formatted(nextProject.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.title").value("Updated title"))
                .andExpect(jsonPath("$.description").value("Updated description"))
                .andExpect(jsonPath("$.projectId").value(nextProject.getId()))
                .andExpect(jsonPath("$.assigneeId").value(nullValue()))
                .andExpect(jsonPath("$.reporterId").value(actor.getId()))
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.priority").value("LOW"))
                .andExpect(jsonPath("$.severity").value("MINOR"))
                .andExpect(jsonPath("$.environment").value("Staging"))
                .andExpect(jsonPath("$.updatedAt").isNotEmpty());
    }

    @Test
    void updateMissingBugReturns404() throws Exception {
        Project project = persistProject();

        mockMvc.perform(put("/api/bugs/BUG-MISSING-" + uniqueSuffix())
                        .with(com.defectflow.support.TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Does not exist",
                                  "projectId": %d,
                                  "priority": "LOW",
                                  "severity": "MINOR"
                                }
                                """.formatted(project.getId())))
                .andExpect(status().isNotFound());
    }

    @Test
    void updateInvalidTitleOrPriorityReturns400() throws Exception {
        Project project = persistProject();
        User reporter = persistUser();
        String code = uniqueCode();
        createBug(code, project.getId(), reporter.getId());

        mockMvc.perform(put("/api/bugs/" + code).with(com.defectflow.support.TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "   ",
                                  "projectId": %d,
                                  "priority": "LOW",
                                  "severity": "MINOR"
                                }
                                """.formatted(project.getId())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Bug title is required."));

        mockMvc.perform(put("/api/bugs/" + code).with(com.defectflow.support.TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Still valid title",
                                  "projectId": %d,
                                  "priority": "URGENT",
                                  "severity": "MINOR"
                                }
                                """.formatted(project.getId())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Bug priority must be LOW, MEDIUM, HIGH, or CRITICAL."));
    }

    @Test
    void updateMissingProjectOrAssigneeReturns400() throws Exception {
        Project project = persistProject();
        User reporter = persistUser();
        String code = uniqueCode();
        createBug(code, project.getId(), reporter.getId());

        mockMvc.perform(put("/api/bugs/" + code).with(com.defectflow.support.TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Missing project",
                                  "projectId": %d,
                                  "priority": "LOW",
                                  "severity": "MINOR"
                                }
                                """.formatted(Long.MAX_VALUE)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Project was not found."));

        mockMvc.perform(put("/api/bugs/" + code).with(com.defectflow.support.TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Missing assignee",
                                  "projectId": %d,
                                  "assigneeId": %d,
                                  "priority": "LOW",
                                  "severity": "MINOR"
                                }
                                """.formatted(project.getId(), Long.MAX_VALUE)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Assignee was not found."));
    }

    @Test
    void updateNullAssigneeIsAccepted() throws Exception {
        Project project = persistProject();
        User reporter = persistUser();
        String code = uniqueCode();
        createBug(code, project.getId(), reporter.getId());

        mockMvc.perform(put("/api/bugs/" + code).with(com.defectflow.support.TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Assigned then unassigned",
                                  "projectId": %d,
                                  "assigneeId": null,
                                  "priority": "HIGH",
                                  "severity": "MAJOR"
                                }
                                """.formatted(project.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assigneeId").value(nullValue()))
                .andExpect(jsonPath("$.reporterId").value(actor.getId()))
                .andExpect(jsonPath("$.code").value(code));
    }

    @Test
    void allowedStatusTransitionsSucceed() throws Exception {
        Project project = persistProject();
        User reporter = persistUser();
        String code = uniqueCode();
        createBug(code, project.getId(), reporter.getId());

        patchStatus(code, "IN_PROGRESS", "IN_PROGRESS");
        patchStatus(code, "FIXED", "FIXED");
        patchStatus(code, "READY_FOR_QA", "READY_FOR_QA");
        patchStatus(code, "VERIFIED", "VERIFIED");
        mockMvc.perform(patch("/api/bugs/" + code + "/status").with(com.defectflow.support.TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"CLOSED"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.updatedAt").isNotEmpty());
    }

    @Test
    void readyForQaCanBeReopenedThenStarted() throws Exception {
        Project project = persistProject();
        User reporter = persistUser();
        String code = uniqueCode();
        createBug(code, project.getId(), reporter.getId());

        patchStatus(code, "IN_PROGRESS", "IN_PROGRESS");
        patchStatus(code, "FIXED", "FIXED");
        patchStatus(code, "READY_FOR_QA", "READY_FOR_QA");
        patchStatus(code, "REOPENED", "REOPENED");
        patchStatus(code, "IN_PROGRESS", "IN_PROGRESS");
    }

    @Test
    void invalidStatusTransitionReturns400() throws Exception {
        Project project = persistProject();
        User reporter = persistUser();
        String code = uniqueCode();
        createBug(code, project.getId(), reporter.getId());

        mockMvc.perform(patch("/api/bugs/" + code + "/status").with(com.defectflow.support.TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"CLOSED"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("This status change is not allowed for the current bug state."));
    }

    @Test
    void invalidTargetStatusReturns400() throws Exception {
        Project project = persistProject();
        User reporter = persistUser();
        String code = uniqueCode();
        createBug(code, project.getId(), reporter.getId());

        mockMvc.perform(patch("/api/bugs/" + code + "/status").with(com.defectflow.support.TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"DONE"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Bug status must be OPEN, IN_PROGRESS, FIXED, READY_FOR_QA, REOPENED, VERIFIED, or CLOSED."));
    }

    @Test
    void statusChangeForUnknownBugReturns404() throws Exception {
        mockMvc.perform(patch("/api/bugs/BUG-MISSING-" + uniqueSuffix() + "/status")
                        .with(com.defectflow.support.TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"IN_PROGRESS"}
                                """))
                .andExpect(status().isNotFound());
    }

    @Test
    void listCommentsForBugReturnsEmptyArray() throws Exception {
        Project project = persistProject();
        User reporter = persistUser();
        String code = uniqueCode();
        createBug(code, project.getId(), reporter.getId());

        mockMvc.perform(get("/api/bugs/" + code + "/comments").with(com.defectflow.support.TestUsers.session(actor)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void createCommentThenListReturnsTheSavedComment() throws Exception {
        Project project = persistProject();
        User reporter = persistUser();
        User author = persistUser("Comment Author");
        String code = uniqueCode();
        createBug(code, project.getId(), reporter.getId());

        mockMvc.perform(post("/api/bugs/" + code + "/comments").with(com.defectflow.support.TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "body": "Reproduced on staging.",
                                  "authorId": %d
                                }
                                """.formatted(author.getId())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.body").value("Reproduced on staging."))
                .andExpect(jsonPath("$.authorName").value(actor.getFullName()))
                .andExpect(jsonPath("$.createdAt").isNotEmpty())
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.authorId").doesNotExist());

        mockMvc.perform(get("/api/bugs/" + code + "/comments").with(com.defectflow.support.TestUsers.session(actor)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].body").value("Reproduced on staging."))
                .andExpect(jsonPath("$[0].authorName").value(actor.getFullName()))
                .andExpect(jsonPath("$[0].createdAt").isNotEmpty())
                .andExpect(jsonPath("$[0].passwordHash").doesNotExist());
    }

    @Test
    void blankCommentTextReturns400() throws Exception {
        Project project = persistProject();
        User reporter = persistUser();
        String code = uniqueCode();
        createBug(code, project.getId(), reporter.getId());

        mockMvc.perform(post("/api/bugs/" + code + "/comments").with(com.defectflow.support.TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "body": "   ",
                                  "authorId": %d
                                }
                                """.formatted(reporter.getId())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Comment text is required."));
    }

    @Test
    void commentForMissingBugReturns404() throws Exception {
        User author = persistUser();

        mockMvc.perform(get("/api/bugs/BUG-MISSING-" + uniqueSuffix() + "/comments").with(com.defectflow.support.TestUsers.session(actor)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Bug was not found."));

        mockMvc.perform(post("/api/bugs/BUG-MISSING-" + uniqueSuffix() + "/comments")
                        .with(com.defectflow.support.TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "body": "Should not be saved",
                                  "authorId": %d
                                }
                                """.formatted(author.getId())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Bug was not found."));
    }

    @Test
    void commentIgnoresClientAuthorIdAndUsesSession() throws Exception {
        Project project = persistProject();
        User reporter = persistUser();
        String code = uniqueCode();
        createBug(code, project.getId(), reporter.getId());

        mockMvc.perform(post("/api/bugs/" + code + "/comments").with(com.defectflow.support.TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "body": "Author comes from the session",
                                  "authorId": %d
                                }
                                """.formatted(Long.MAX_VALUE)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.body").value("Author comes from the session"));
    }

    private void createBug(String code, Long projectId, Long reporterId) throws Exception {
        mockMvc.perform(post("/api/bugs").with(com.defectflow.support.TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "code": "%s",
                                  "title": "API test bug",
                                  "projectId": %d,
                                  "reporterId": %d,
                                  "priority": "HIGH",
                                  "severity": "MAJOR"
                                }
                                """.formatted(code, projectId, reporterId)))
                .andExpect(status().isCreated());
    }

    private void patchStatus(String code, String status, String expected) throws Exception {
        mockMvc.perform(patch("/api/bugs/" + code + "/status").with(com.defectflow.support.TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"%s"}
                                """.formatted(status)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(expected));
    }

    private Project persistProject() {
        Project project = new Project();
        project.setCode("PRJ-" + uniqueSuffix());
        project.setName("Bug API Test Project");
        project.setDescription("");
        project.setStatus("ACTIVE");
        return projectRepository.saveAndFlush(project);
    }

    private User persistUser() {
        return persistUser("Bug API Test User");
    }

    private User persistUser(String fullName) {
        String suffix = uniqueSuffix();
        User user = new User();
        user.setCode("USR-" + suffix);
        user.setUsername("bugapi_" + suffix);
        user.setFullName(fullName);
        user.setEmail("bugapi_" + suffix + "@example.test");
        user.setPasswordHash("test-hash-not-a-password");
        user.setRole("QA");
        user.setStatus("ACTIVE");
        return userRepository.saveAndFlush(user);
    }

    private static String uniqueCode() {
        return "BUG-API-" + uniqueSuffix();
    }

    private static String uniqueSuffix() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }
}
