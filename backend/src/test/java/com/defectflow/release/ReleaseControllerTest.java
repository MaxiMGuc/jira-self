package com.defectflow.release;

import com.defectflow.project.Project;
import com.defectflow.project.ProjectMembership;
import com.defectflow.project.repository.ProjectMembershipRepository;
import com.defectflow.project.repository.ProjectRepository;
import com.defectflow.release.repository.ReleaseRepository;
import com.defectflow.support.TestUsers;
import com.defectflow.user.User;
import com.defectflow.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertThrows;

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
class ReleaseControllerTest {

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

    @Autowired
    private ReleaseRepository releaseRepository;

    private User admin;

    @BeforeEach
    void persistAdmin() {
        admin = TestUsers.persist(userRepository, passwordEncoder, "ADMIN");
    }

    @Test
    void createGetUpdateAndListRelease() throws Exception {
        Project project = persistOwnedProject(admin);
        String version = "1.0." + uniqueSuffix().substring(0, 6);

        mockMvc.perform(post("/api/releases").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"version":"","name":"First cut","projectId":%d,"targetDate":"2026-03-01"}
                                """.formatted(project.getId())))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/releases").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "version": "%s",
                                  "name": "First cut",
                                  "description": "Initial planned release",
                                  "projectId": %d
                                }
                                """.formatted(version, project.getId())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Target date is required."));

        MvcResult created = mockMvc.perform(post("/api/releases").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody(version, project.getId(), "First cut", "2026-03-01")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").isNotEmpty())
                .andExpect(jsonPath("$.version").value(version))
                .andExpect(jsonPath("$.name").value("First cut"))
                .andExpect(jsonPath("$.status").value("PLANNED"))
                .andExpect(jsonPath("$.targetDate").value("2026-03-01"))
                .andExpect(jsonPath("$.releasedAt").value(nullValue()))
                .andExpect(jsonPath("$.projectId").value(project.getId()))
                .andReturn();
        String code = readCode(created);

        mockMvc.perform(get("/api/releases/" + code).with(TestUsers.session(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.createdByName").value(admin.getFullName()));

        mockMvc.perform(put("/api/releases/" + code).with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "version": "%s",
                                  "name": "First cut updated",
                                  "description": "Edited",
                                  "targetDate": "2026-04-15"
                                }
                                """.formatted(version)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("First cut updated"))
                .andExpect(jsonPath("$.targetDate").value("2026-04-15"))
                .andExpect(jsonPath("$.status").value("PLANNED"));

        mockMvc.perform(get("/api/releases").param("projectCode", project.getCode())
                        .with(TestUsers.session(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].code").value(code));
    }

    @Test
    void duplicateVersionInSameProjectReturns409() throws Exception {
        Project project = persistOwnedProject(admin);
        Project other = persistOwnedProject(admin);
        String version = "2.0." + uniqueSuffix().substring(0, 6);
        createRelease(admin, version, project.getId());

        mockMvc.perform(post("/api/releases").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody(version.toUpperCase(), project.getId(), "Copy", "2026-05-01")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message")
                        .value("A release with this version already exists in the project."));

        mockMvc.perform(post("/api/releases").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody(version, other.getId(), "Other project", "2026-05-01")))
                .andExpect(status().isCreated());
    }

    @Test
    void updateRejectsCaseInsensitiveDuplicateVersion() throws Exception {
        Project project = persistOwnedProject(admin);
        String version = "upd." + uniqueSuffix().substring(0, 6);
        String first = createRelease(admin, version, project.getId());
        String second = createRelease(admin, "other." + uniqueSuffix().substring(0, 6), project.getId());

        mockMvc.perform(put("/api/releases/" + second).with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "version": "%s",
                                  "name": "Clash",
                                  "description": "",
                                  "targetDate": "2026-08-01"
                                }
                                """.formatted(version.toUpperCase())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message")
                        .value("A release with this version already exists in the project."));

        mockMvc.perform(put("/api/releases/" + first).with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "version": "%s",
                                  "name": "Same version kept",
                                  "description": "",
                                  "targetDate": "2026-08-01"
                                }
                                """.formatted(version)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(version));
    }

    @Test
    void postgresRejectsCaseInsensitiveDuplicateWhenJavaCheckIsSkipped() {
        Project project = persistOwnedProject(admin);
        releaseRepository.saveAndFlush(newRelease(project, "REL-CI-" + uniqueSuffix(), "MixCase"));
        assertThrows(DataIntegrityViolationException.class, () ->
                releaseRepository.saveAndFlush(newRelease(project, "REL-CJ-" + uniqueSuffix(), "mixcase")));
    }

    private Release newRelease(Project project, String code, String version) {
        Release release = new Release();
        release.setCode(code);
        release.setVersion(version);
        release.setName("Direct " + version);
        release.setDescription("");
        release.setStatus("PLANNED");
        release.setTargetDate(LocalDate.of(2026, 1, 1));
        release.setProject(project);
        release.setCreatedBy(admin);
        release.setUpdatedAt(Instant.now());
        return release;
    }

    @Test
    void statusTransitionsAndInvalidJump() throws Exception {
        Project project = persistOwnedProject(admin);
        String code = createRelease(admin, "3.0." + uniqueSuffix().substring(0, 6), project.getId());

        mockMvc.perform(patch("/api/releases/" + code + "/status").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"RELEASED\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("This status change is not allowed for the current release state."));

        mockMvc.perform(patch("/api/releases/" + code + "/status").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"IN_PROGRESS\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.releasedAt").value(nullValue()));

        mockMvc.perform(patch("/api/releases/" + code + "/status").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"RELEASED\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message")
                        .value("This release cannot be marked released because the quality gate did not pass."));

        mockMvc.perform(patch("/api/releases/" + code + "/status").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"CANCELLED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    void missingReleaseAndProjectReturn404() throws Exception {
        mockMvc.perform(get("/api/releases/REL-missing").with(TestUsers.session(admin)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Release was not found."));

        mockMvc.perform(get("/api/releases").param("projectCode", "PRJ-missing")
                        .with(TestUsers.session(admin)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Project was not found."));

        mockMvc.perform(post("/api/releases").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody("9.9.9", 9_999_999_999L, "Gone", "2026-01-01")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Project was not found."));
    }

    @Test
    void qaAndDeveloperCanViewButCannotChange() throws Exception {
        User qa = TestUsers.persist(userRepository, passwordEncoder, "QA");
        User developer = TestUsers.persist(userRepository, passwordEncoder, "DEVELOPER");
        User outsider = TestUsers.persist(userRepository, passwordEncoder, "QA");
        Project project = persistOwnedProject(admin);
        persistMembership(project, qa, "ACTIVE", admin);
        persistMembership(project, developer, "ACTIVE", admin);
        String code = createRelease(admin, "4.0." + uniqueSuffix().substring(0, 6), project.getId());

        mockMvc.perform(get("/api/releases/" + code).with(TestUsers.session(qa)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/releases/" + code).with(TestUsers.session(developer)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/releases/" + code).with(TestUsers.session(outsider)))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/releases").with(TestUsers.session(qa))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody("4.1.0", project.getId(), "QA cut", "2026-06-01")))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/releases/" + code).with(TestUsers.session(developer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"version":"4.0.1","name":"Nope","description":"","targetDate":"2026-06-01"}
                                """))
                .andExpect(status().isForbidden());
        mockMvc.perform(patch("/api/releases/" + code + "/status").with(TestUsers.session(qa))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"IN_PROGRESS\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void projectManagerManagesOwnProjectsOnly() throws Exception {
        User manager = TestUsers.persist(userRepository, passwordEncoder, "PROJECT_MANAGER");
        User otherManager = TestUsers.persist(userRepository, passwordEncoder, "PROJECT_MANAGER");
        Project owned = persistOwnedProject(manager);
        Project other = persistOwnedProject(otherManager);

        MvcResult created = mockMvc.perform(post("/api/releases").with(TestUsers.session(manager))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody("5.0." + uniqueSuffix().substring(0, 6), owned.getId(), "Owned", "2026-07-01")))
                .andExpect(status().isCreated())
                .andReturn();
        String ownedCode = readCode(created);

        mockMvc.perform(post("/api/releases").with(TestUsers.session(manager))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody("5.1.0", other.getId(), "Foreign", "2026-07-01")))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/releases/" + ownedCode).with(TestUsers.session(otherManager)))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/releases").param("projectCode", other.getCode())
                        .with(TestUsers.session(manager)))
                .andExpect(status().isForbidden());
    }

    private String createRelease(User actor, String version, Long projectId) throws Exception {
        MvcResult created = mockMvc.perform(post("/api/releases").with(TestUsers.session(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody(version, projectId, "Release " + version, "2026-03-01")))
                .andExpect(status().isCreated())
                .andReturn();
        return readCode(created);
    }

    private static String createBody(String version, long projectId, String name, String targetDate) {
        return """
                {
                  "version": "%s",
                  "name": "%s",
                  "description": "Notes",
                  "projectId": %d,
                  "targetDate": "%s"
                }
                """.formatted(version, name, projectId, targetDate);
    }

    private static String readCode(MvcResult result) throws Exception {
        Matcher matcher = Pattern.compile("\"code\"\\s*:\\s*\"([^\"]+)\"").matcher(result.getResponse().getContentAsString());
        if (!matcher.find()) {
            throw new IllegalStateException("Missing release code");
        }
        return matcher.group(1);
    }

    private Project persistOwnedProject(User owner) {
        Project project = new Project();
        project.setCode("PRJ-" + uniqueSuffix());
        project.setName("Release project");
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

    private static String uniqueSuffix() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }
}
