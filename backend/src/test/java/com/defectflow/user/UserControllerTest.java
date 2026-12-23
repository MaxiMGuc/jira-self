package com.defectflow.user;

import com.defectflow.support.TestUsers;
import com.defectflow.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class UserControllerTest {

    @Autowired
    private MockMvc mockMvc;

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
    void createAndGetUser() throws Exception {
        String suffix = uniqueSuffix();
        String username = "user_" + suffix;
        String email = "user_" + suffix + "@example.test";

        MvcResult created = mockMvc.perform(post("/api/users").with(com.defectflow.support.TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validUserJson(username, email, "QA")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.code").value(startsWith("user-")))
                .andExpect(jsonPath("$.username").value(username))
                .andExpect(jsonPath("$.fullName").value("API Test User"))
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.role").value("QA"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.createdAt").isNotEmpty())
                .andExpect(jsonPath("$.updatedAt").isNotEmpty())
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andReturn();

        String location = created.getResponse().getHeader("Location");

        mockMvc.perform(get(location).with(com.defectflow.support.TestUsers.session(actor)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value(username))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    @Test
    void listUsersReturns200WithoutPasswordHashes() throws Exception {
        String suffix = uniqueSuffix();
        mockMvc.perform(post("/api/users").with(com.defectflow.support.TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validUserJson("list_" + suffix, "list_" + suffix + "@example.test", "DEVELOPER")))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/users").with(com.defectflow.support.TestUsers.session(actor)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$.length()").value(greaterThanOrEqualTo(1)))
                .andExpect(jsonPath("$[*].password").doesNotExist())
                .andExpect(jsonPath("$[*].passwordHash").doesNotExist());
    }

    @Test
    void missingUserReturns404() throws Exception {
        mockMvc.perform(get("/api/users/" + Long.MAX_VALUE).with(com.defectflow.support.TestUsers.session(actor)))
                .andExpect(status().isNotFound());
    }

    @Test
    void blankRequiredFieldsReturn400() throws Exception {
        mockMvc.perform(post("/api/users").with(com.defectflow.support.TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "   ",
                                  "fullName": "Valid Name",
                                  "email": "valid@example.test",
                                  "password": "ValidPass123",
                                  "role": "QA"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Username is required."));
    }

    @Test
    void invalidRoleReturns400() throws Exception {
        String suffix = uniqueSuffix();
        mockMvc.perform(post("/api/users").with(com.defectflow.support.TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validUserJson("role_" + suffix, "role_" + suffix + "@example.test", "SUPERUSER")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("User role must be ADMIN, PROJECT_MANAGER, QA, or DEVELOPER."));
    }

    @Test
    void duplicateUsernameReturns409() throws Exception {
        String suffix = uniqueSuffix();
        String username = "dupuser_" + suffix;

        mockMvc.perform(post("/api/users").with(com.defectflow.support.TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validUserJson(username, "one_" + suffix + "@example.test", "QA")))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/users").with(com.defectflow.support.TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validUserJson(username.toUpperCase(), "two_" + suffix + "@example.test", "QA")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("A user with this username already exists."));
    }

    @Test
    void duplicateEmailReturns409() throws Exception {
        String suffix = uniqueSuffix();
        String email = "dup_" + suffix + "@example.test";

        mockMvc.perform(post("/api/users").with(com.defectflow.support.TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validUserJson("mailone_" + suffix, email, "QA")))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/users").with(com.defectflow.support.TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validUserJson("mailtwo_" + suffix, email.toUpperCase(), "QA")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("A user with this email already exists."));
    }

    @Test
    void nonAdminCannotListTheDirectory() throws Exception {
        User qa = TestUsers.persist(userRepository, passwordEncoder, "QA");
        User manager = TestUsers.persist(userRepository, passwordEncoder, "PROJECT_MANAGER");

        mockMvc.perform(get("/api/users").with(TestUsers.session(qa)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/users").with(TestUsers.session(manager)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/users/search").param("q", qa.getUsername().substring(0, 4))
                        .with(TestUsers.session(qa)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/users/search").param("q", qa.getUsername().substring(0, 4))
                        .with(TestUsers.session(manager)))
                .andExpect(status().isOk());
    }

    @Test
    void adminCanChangeRoleAndStatusButNotOwnRole() throws Exception {
        User qa = TestUsers.persist(userRepository, passwordEncoder, "QA");

        mockMvc.perform(patch("/api/users/" + qa.getId() + "/role").with(TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"DEVELOPER\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("DEVELOPER"))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());

        mockMvc.perform(patch("/api/users/" + actor.getId() + "/role").with(TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"QA\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/users/" + qa.getId() + "/status").with(TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"INACTIVE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("INACTIVE"));

        mockMvc.perform(patch("/api/users/" + qa.getId() + "/status").with(TestUsers.session(qa))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"ACTIVE\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void lastActiveAdminCannotBeDeactivated() throws Exception {
        java.util.List<User> otherAdmins = userRepository.findAll().stream()
                .filter(item -> "ADMIN".equals(item.getRole())
                        && "ACTIVE".equals(item.getStatus())
                        && !item.getId().equals(actor.getId()))
                .toList();
        for (User admin : otherAdmins) {
            mockMvc.perform(patch("/api/users/" + admin.getId() + "/status").with(TestUsers.session(actor))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"status\":\"INACTIVE\"}"))
                    .andExpect(status().isOk());
        }

        mockMvc.perform(patch("/api/users/" + actor.getId() + "/status").with(TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"INACTIVE\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(patch("/api/users/" + actor.getId() + "/role").with(TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"QA\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void savedPasswordIsBcryptHashNotPlaintext() throws Exception {
        String suffix = uniqueSuffix();
        String password = "PlaintextPass-" + suffix;

        MvcResult created = mockMvc.perform(post("/api/users").with(com.defectflow.support.TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "hash_%s",
                                  "fullName": "API Test User",
                                  "email": "hash_%s@example.test",
                                  "password": "%s",
                                  "role": "QA"
                                }
                                """.formatted(suffix, suffix, password)))
                .andExpect(status().isCreated())
                .andReturn();

        String location = created.getResponse().getHeader("Location");
        long id = Long.parseLong(location.substring(location.lastIndexOf('/') + 1));

        User saved = userRepository.findById(id).orElseThrow();
        assertNotEquals(password, saved.getPasswordHash());
        assertTrue(saved.getPasswordHash().startsWith("$2"));
        assertTrue(new BCryptPasswordEncoder().matches(password, saved.getPasswordHash()));
    }

    private static String validUserJson(String username, String email, String role) {
        return """
                {
                  "username": "%s",
                  "fullName": "API Test User",
                  "email": "%s",
                  "password": "ValidPass123",
                  "role": "%s"
                }
                """.formatted(username, email, role);
    }

    private static String uniqueSuffix() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }
}
