package com.defectflow.project;

import com.defectflow.support.TestUsers;
import com.defectflow.user.User;
import com.defectflow.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ProjectControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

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
    void listProjectsReturns200() throws Exception {
        mockMvc.perform(get("/api/projects").with(com.defectflow.support.TestUsers.session(actor)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$.length()").value(greaterThanOrEqualTo(0)));
    }

    @Test
    void createAndGetProject() throws Exception {
        String code = uniqueCode();
        String body = """
                {
                  "code": "%s",
                  "name": "API Test Project"
                }
                """.formatted(code);

        MvcResult created = mockMvc.perform(post("/api/projects").with(com.defectflow.support.TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.name").value("API Test Project"))
                .andExpect(jsonPath("$.description").value(""))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.createdAt").isNotEmpty())
                .andExpect(jsonPath("$.updatedAt").isNotEmpty())
                .andReturn();

        String location = created.getResponse().getHeader("Location");

        mockMvc.perform(get(location).with(com.defectflow.support.TestUsers.session(actor)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.name").value("API Test Project"));
    }

    @Test
    void missingProjectReturns404() throws Exception {
        mockMvc.perform(get("/api/projects/" + Long.MAX_VALUE).with(com.defectflow.support.TestUsers.session(actor)))
                .andExpect(status().isNotFound());
    }

    @Test
    void invalidProjectReturns400() throws Exception {
        mockMvc.perform(post("/api/projects").with(com.defectflow.support.TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "   "
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Project name is required."));
    }

    @Test
    void createWithoutCodeGeneratesReadableCode() throws Exception {
        mockMvc.perform(post("/api/projects").with(com.defectflow.support.TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Generated Code Project"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value(startsWith("PRJ-")))
                .andExpect(jsonPath("$.name").value("Generated Code Project"));
    }

    @Test
    void duplicateProjectCodeReturns409() throws Exception {
        String code = uniqueCode();
        String body = """
                {
                  "code": "%s",
                  "name": "Original Project"
                }
                """.formatted(code);

        mockMvc.perform(post("/api/projects").with(com.defectflow.support.TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/projects").with(com.defectflow.support.TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("A project with this code already exists."));
    }

    @Test
    void updateExistingProjectReturns200() throws Exception {
        String location = createProject(uniqueCode(), "Before Update");

        mockMvc.perform(put(location).with(com.defectflow.support.TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "After Update",
                                  "description": "Edited from tests",
                                  "status": "ON_HOLD"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("After Update"))
                .andExpect(jsonPath("$.description").value("Edited from tests"))
                .andExpect(jsonPath("$.status").value("ON_HOLD"))
                .andExpect(jsonPath("$.updatedAt").isNotEmpty());
    }

    @Test
    void updateMissingProjectReturns404() throws Exception {
        mockMvc.perform(put("/api/projects/" + Long.MAX_VALUE).with(com.defectflow.support.TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Does not exist",
                                  "status": "ACTIVE"
                                }
                                """))
                .andExpect(status().isNotFound());
    }

    @Test
    void invalidUpdateReturns400() throws Exception {
        String location = createProject(uniqueCode(), "Valid Project");

        mockMvc.perform(put(location).with(com.defectflow.support.TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "   ",
                                  "status": "ACTIVE"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Project name is required."));
    }

    @Test
    void deleteExistingProjectReturns204() throws Exception {
        String location = createProject(uniqueCode(), "To Delete");

        mockMvc.perform(delete(location).with(com.defectflow.support.TestUsers.session(actor)))
                .andExpect(status().isNoContent());

        mockMvc.perform(get(location).with(com.defectflow.support.TestUsers.session(actor)))
                .andExpect(status().isNotFound());
    }

    @Test
    void deleteMissingProjectReturns404() throws Exception {
        mockMvc.perform(delete("/api/projects/" + Long.MAX_VALUE).with(com.defectflow.support.TestUsers.session(actor)))
                .andExpect(status().isNotFound());
    }

    @Test
    void deleteProjectWithRelatedBugReturns409() throws Exception {
        String location = createProject(uniqueCode(), "Has Related Bug");
        long projectId = Long.parseLong(location.substring(location.lastIndexOf('/') + 1));

        String userKey = uniqueCode();
        Long reporterId = jdbcTemplate.queryForObject(
                """
                        INSERT INTO users (code, username, full_name, email, password_hash, role, status)
                        VALUES (?, ?, ?, ?, 'test-hash', 'QA', 'ACTIVE')
                        RETURNING id
                        """,
                Long.class,
                userKey,
                "user_" + userKey,
                "Test User",
                userKey.toLowerCase() + "@example.test"
        );

        jdbcTemplate.update(
                """
                        INSERT INTO bugs (code, title, project_id, priority, severity, reporter_id)
                        VALUES (?, 'Blocks project delete', ?, 'LOW', 'MINOR', ?)
                        """,
                uniqueCode(),
                projectId,
                reporterId
        );

        mockMvc.perform(delete(location).with(com.defectflow.support.TestUsers.session(actor)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message")
                        .value("Project cannot be deleted while related records still exist."));
    }

    private String createProject(String code, String name) throws Exception {
        MvcResult created = mockMvc.perform(post("/api/projects").with(com.defectflow.support.TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "code": "%s",
                                  "name": "%s"
                                }
                                """.formatted(code, name)))
                .andExpect(status().isCreated())
                .andReturn();
        return created.getResponse().getHeader("Location");
    }

    private static String uniqueCode() {
        return "API-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }
}
