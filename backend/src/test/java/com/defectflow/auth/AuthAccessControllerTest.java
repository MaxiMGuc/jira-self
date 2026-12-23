package com.defectflow.auth;

import com.defectflow.project.Project;
import com.defectflow.project.repository.ProjectRepository;
import com.defectflow.support.TestUsers;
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

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AuthAccessControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ProjectRepository projectRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void registerRejectsAdminAndDuplicateThenLogsIn() throws Exception {
        String suffix = uniqueSuffix();
        String username = "qa_" + suffix;
        String email = "qa_" + suffix + "@example.test";

        mockMvc.perform(post("/api/auth/register").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerJson(username, email, "ADMIN")))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/auth/register").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerJson(username, email, "QA")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("QA"))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());

        mockMvc.perform(post("/api/auth/register").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerJson(username.toUpperCase(), "other_" + suffix + "@example.test", "QA")))
                .andExpect(status().isConflict());

        mockMvc.perform(post("/api/auth/login").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"identifier":"%s","password":"Password123"}
                                """.formatted(username)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value(username));
    }

    @Test
    void inactiveUserCannotLoginAndProtectedApiRequiresSession() throws Exception {
        User inactive = TestUsers.persist(userRepository, passwordEncoder, "QA", "INACTIVE", "Password123");

        mockMvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/auth/login").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"identifier":"%s","password":"Password123"}
                                """.formatted(inactive.getUsername())))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void projectManagerDoesNotSeeAnotherManagersProject() throws Exception {
        User first = TestUsers.persist(userRepository, passwordEncoder, "PROJECT_MANAGER");
        User second = TestUsers.persist(userRepository, passwordEncoder, "PROJECT_MANAGER");
        Project owned = persistProject(first);

        mockMvc.perform(get("/api/projects").with(TestUsers.session(second)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", not(hasItem(owned.getId().intValue()))));

        mockMvc.perform(get("/api/projects/" + owned.getId()).with(TestUsers.session(second)))
                .andExpect(status().isForbidden());
    }

    @Test
    void pendingInvitationDoesNotGrantAccessUntilAccepted() throws Exception {
        User manager = TestUsers.persist(userRepository, passwordEncoder, "PROJECT_MANAGER");
        User qa = TestUsers.persist(userRepository, passwordEncoder, "QA");
        Project project = persistProject(manager);

        mockMvc.perform(post("/api/projects/" + project.getId() + "/invitations")
                        .with(TestUsers.session(manager))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":%d}".formatted(qa.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"));

        mockMvc.perform(get("/api/projects/" + project.getId()).with(TestUsers.session(qa)))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/invitations").with(TestUsers.session(qa)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].projectId").value(project.getId()));
    }

    @Test
    void dashboardIsRoleScoped() throws Exception {
        User admin = TestUsers.persist(userRepository, passwordEncoder, "ADMIN");
        User manager = TestUsers.persist(userRepository, passwordEncoder, "PROJECT_MANAGER");
        persistProject(manager);

        mockMvc.perform(get("/api/dashboard").with(TestUsers.session(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ADMIN"))
                .andExpect(jsonPath("$.stats.projectCount").isNumber());

        mockMvc.perform(get("/api/dashboard").with(TestUsers.session(manager)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("PROJECT_MANAGER"))
                .andExpect(jsonPath("$.stats.projectCount").value(1));
    }

    private Project persistProject(User owner) {
        Project project = new Project();
        project.setCode("PRJ-" + uniqueSuffix());
        project.setName("Owned project");
        project.setDescription("");
        project.setStatus("ACTIVE");
        project.setOwner(owner);
        return projectRepository.saveAndFlush(project);
    }

    private static String registerJson(String username, String email, String role) {
        return """
                {
                  "fullName": "Registered User",
                  "username": "%s",
                  "email": "%s",
                  "password": "Password123",
                  "confirmPassword": "Password123",
                  "role": "%s"
                }
                """.formatted(username, email, role);
    }

    private static String uniqueSuffix() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }
}
