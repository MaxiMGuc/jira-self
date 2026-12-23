package com.defectflow.bug;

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
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.hamcrest.Matchers.hasItem;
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
class BugLifecycleAssignmentTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ProjectRepository projectRepository;

    @Autowired
    private ProjectMembershipRepository membershipRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private User admin;

    @BeforeEach
    void persistAdmin() {
        admin = TestUsers.persist(userRepository, passwordEncoder, "ADMIN");
    }

    @Test
    void adminCanReopenClosedBugWithReasonHistoryAndComment() throws Exception {
        Project project = persistProject(admin);
        String code = uniqueCode();
        createBug(code, project.getId());
        closeBug(code);

        mockMvc.perform(patch("/api/bugs/" + code + "/status").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"REOPENED","reason":"Regression after the release"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REOPENED"))
                .andExpect(jsonPath("$.code").value(code));

        mockMvc.perform(get("/api/bugs/" + code + "/history").with(TestUsers.session(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].eventType").value(hasItem("STATUS_CHANGED")))
                .andExpect(jsonPath("$[*].oldValue").value(hasItem("CLOSED")))
                .andExpect(jsonPath("$[*].newValue").value(hasItem("REOPENED")));

        mockMvc.perform(get("/api/bugs/" + code + "/comments").with(TestUsers.session(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].body").value(hasItem("Regression after the release")));
    }

    @Test
    void owningPmCanReopenClosedBug() throws Exception {
        User pm = TestUsers.persist(userRepository, passwordEncoder, "PROJECT_MANAGER");
        Project project = persistProject(pm);
        String code = uniqueCode();
        createBug(code, project.getId());
        closeBug(code);

        mockMvc.perform(patch("/api/bugs/" + code + "/status").with(TestUsers.session(pm))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"REOPENED","reason":"Still fails on staging"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REOPENED"))
                .andExpect(jsonPath("$.code").value(code));
    }

    @Test
    void activeQaMemberCanReopenClosedBug() throws Exception {
        User qa = TestUsers.persist(userRepository, passwordEncoder, "QA");
        Project project = persistProject(admin);
        persistMembership(project, qa, "ACTIVE", admin);
        String code = uniqueCode();
        createBug(code, project.getId());
        closeBug(code);

        mockMvc.perform(patch("/api/bugs/" + code + "/status").with(TestUsers.session(qa))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"REOPENED","reason":"Failed verification after deploy"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REOPENED"));
    }

    @Test
    void assignedDeveloperCanSendFixedBugToQaAndHistoryRecordsIt() throws Exception {
        User developer = TestUsers.persist(userRepository, passwordEncoder, "DEVELOPER");
        Project project = persistProject(admin);
        persistMembership(project, developer, "ACTIVE", admin);
        String code = uniqueCode();
        createAssignedBug(code, project.getId(), developer.getId());
        patchStatus(code, "IN_PROGRESS");
        patchStatus(code, "FIXED");

        mockMvc.perform(patch("/api/bugs/" + code + "/status").with(TestUsers.session(developer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"READY_FOR_QA"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("READY_FOR_QA"));

        mockMvc.perform(get("/api/bugs/" + code + "/history").with(TestUsers.session(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].eventType").value(hasItem("STATUS_CHANGED")))
                .andExpect(jsonPath("$[*].oldValue").value(hasItem("FIXED")))
                .andExpect(jsonPath("$[*].newValue").value(hasItem("READY_FOR_QA")));
    }

    @Test
    void unassignedDeveloperCannotSendFixedBugToQa() throws Exception {
        User assignee = TestUsers.persist(userRepository, passwordEncoder, "DEVELOPER");
        User other = TestUsers.persist(userRepository, passwordEncoder, "DEVELOPER");
        Project project = persistProject(admin);
        persistMembership(project, assignee, "ACTIVE", admin);
        persistMembership(project, other, "ACTIVE", admin);
        String code = uniqueCode();
        createAssignedBug(code, project.getId(), assignee.getId());
        patchStatus(code, "IN_PROGRESS");
        patchStatus(code, "FIXED");

        mockMvc.perform(patch("/api/bugs/" + code + "/status").with(TestUsers.session(other))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"READY_FOR_QA"}
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Developers can change status only on assigned bugs."));
    }

    @Test
    void developerFromAnotherProjectCannotSendFixedBugToQa() throws Exception {
        User assignee = TestUsers.persist(userRepository, passwordEncoder, "DEVELOPER");
        User outsider = TestUsers.persist(userRepository, passwordEncoder, "DEVELOPER");
        Project project = persistProject(admin);
        Project otherProject = persistProject(admin);
        persistMembership(project, assignee, "ACTIVE", admin);
        persistMembership(otherProject, outsider, "ACTIVE", admin);
        String code = uniqueCode();
        createAssignedBug(code, project.getId(), assignee.getId());
        patchStatus(code, "IN_PROGRESS");
        patchStatus(code, "FIXED");

        mockMvc.perform(patch("/api/bugs/" + code + "/status").with(TestUsers.session(outsider))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"READY_FOR_QA"}
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("You do not have access to this project."));
    }

    @Test
    void assignedDeveloperCannotSkipGraphOrChangeStatusViaPut() throws Exception {
        User developer = TestUsers.persist(userRepository, passwordEncoder, "DEVELOPER");
        Project project = persistProject(admin);
        persistMembership(project, developer, "ACTIVE", admin);
        String code = uniqueCode();
        createAssignedBug(code, project.getId(), developer.getId());

        mockMvc.perform(patch("/api/bugs/" + code + "/status").with(TestUsers.session(developer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"READY_FOR_QA"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("This status change is not allowed for the current bug state."));

        patchStatus(code, "IN_PROGRESS");
        patchStatus(code, "FIXED");

        mockMvc.perform(put("/api/bugs/" + code).with(TestUsers.session(developer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Assigned bug",
                                  "description": "Trying to skip QA",
                                  "projectId": %d,
                                  "assigneeId": %d,
                                  "priority": "HIGH",
                                  "severity": "MAJOR",
                                  "status": "READY_FOR_QA"
                                }
                                """.formatted(project.getId(), developer.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FIXED"));
    }

    @Test
    void qaStillCannotSendFixedBugToQa() throws Exception {
        User qa = TestUsers.persist(userRepository, passwordEncoder, "QA");
        User developer = TestUsers.persist(userRepository, passwordEncoder, "DEVELOPER");
        Project project = persistProject(admin);
        persistMembership(project, qa, "ACTIVE", admin);
        persistMembership(project, developer, "ACTIVE", admin);
        String code = uniqueCode();
        createAssignedBug(code, project.getId(), developer.getId());
        patchStatus(code, "IN_PROGRESS");
        patchStatus(code, "FIXED");

        mockMvc.perform(patch("/api/bugs/" + code + "/status").with(TestUsers.session(qa))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"READY_FOR_QA"}
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message")
                        .value("QA can only verify, reopen, or close bugs in the QA states."));
    }

    @Test
    void owningPmCanStillSendFixedBugToQa() throws Exception {
        User pm = TestUsers.persist(userRepository, passwordEncoder, "PROJECT_MANAGER");
        User developer = TestUsers.persist(userRepository, passwordEncoder, "DEVELOPER");
        Project project = persistProject(pm);
        persistMembership(project, developer, "ACTIVE", pm);
        String code = uniqueCode();
        createAssignedBug(code, project.getId(), developer.getId());
        patchStatus(code, "IN_PROGRESS");
        patchStatus(code, "FIXED");

        mockMvc.perform(patch("/api/bugs/" + code + "/status").with(TestUsers.session(pm))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"READY_FOR_QA"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("READY_FOR_QA"));
    }

    @Test
    void developerCannotReopenClosedBug() throws Exception {
        User developer = TestUsers.persist(userRepository, passwordEncoder, "DEVELOPER");
        Project project = persistProject(admin);
        persistMembership(project, developer, "ACTIVE", admin);
        String code = uniqueCode();
        createAssignedBug(code, project.getId(), developer.getId());
        closeBug(code);

        mockMvc.perform(patch("/api/bugs/" + code + "/status").with(TestUsers.session(developer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"REOPENED","reason":"I want to work on it again"}
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Developers cannot reopen closed bugs."));
    }

    @Test
    void blankReopeningReasonIsRejected() throws Exception {
        Project project = persistProject(admin);
        String code = uniqueCode();
        createBug(code, project.getId());
        closeBug(code);

        mockMvc.perform(patch("/api/bugs/" + code + "/status").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"REOPENED","reason":"   "}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("A reopening reason is required."));
    }

    @Test
    void adminCanAssignEligibleDeveloper() throws Exception {
        User developer = TestUsers.persist(userRepository, passwordEncoder, "DEVELOPER");
        Project project = persistProject(admin);
        persistMembership(project, developer, "ACTIVE", admin);
        String code = uniqueCode();

        mockMvc.perform(post("/api/bugs").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createAssignedJson(code, project.getId(), developer.getId())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.assigneeId").value(developer.getId()));
    }

    @Test
    void owningPmCanAssignEligibleDeveloper() throws Exception {
        User pm = TestUsers.persist(userRepository, passwordEncoder, "PROJECT_MANAGER");
        User developer = TestUsers.persist(userRepository, passwordEncoder, "DEVELOPER");
        Project project = persistProject(pm);
        persistMembership(project, developer, "ACTIVE", pm);
        String code = uniqueCode();
        createBug(code, project.getId());

        mockMvc.perform(put("/api/bugs/" + code).with(TestUsers.session(pm))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateAssignedJson(project.getId(), developer.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assigneeId").value(developer.getId()));
    }

    @Test
    void qaCannotAssignDeveloper() throws Exception {
        User qa = TestUsers.persist(userRepository, passwordEncoder, "QA");
        User developer = TestUsers.persist(userRepository, passwordEncoder, "DEVELOPER");
        Project project = persistProject(admin);
        persistMembership(project, qa, "ACTIVE", admin);
        persistMembership(project, developer, "ACTIVE", admin);

        mockMvc.perform(post("/api/bugs").with(TestUsers.session(qa))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createAssignedJson(uniqueCode(), project.getId(), developer.getId())))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message")
                        .value("Only an administrator or the project owner can assign a developer."));
    }

    @Test
    void pmCannotAssignInAnotherManagersProject() throws Exception {
        User owner = TestUsers.persist(userRepository, passwordEncoder, "PROJECT_MANAGER");
        User otherPm = TestUsers.persist(userRepository, passwordEncoder, "PROJECT_MANAGER");
        User developer = TestUsers.persist(userRepository, passwordEncoder, "DEVELOPER");
        Project project = persistProject(owner);
        persistMembership(project, otherPm, "ACTIVE", owner);
        persistMembership(project, developer, "ACTIVE", owner);
        String code = uniqueCode();
        createBug(code, project.getId());

        mockMvc.perform(put("/api/bugs/" + code).with(TestUsers.session(otherPm))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateAssignedJson(project.getId(), developer.getId())))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message")
                        .value("Only an administrator or the project owner can assign a developer."));
    }

    @Test
    void qaCannotBeAssignedAsDeveloper() throws Exception {
        User qa = TestUsers.persist(userRepository, passwordEncoder, "QA");
        Project project = persistProject(admin);
        persistMembership(project, qa, "ACTIVE", admin);

        mockMvc.perform(post("/api/bugs").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createAssignedJson(uniqueCode(), project.getId(), qa.getId())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Assignee must have the DEVELOPER role."));
    }

    @Test
    void pendingDeveloperMembershipIsRejected() throws Exception {
        User developer = TestUsers.persist(userRepository, passwordEncoder, "DEVELOPER");
        Project project = persistProject(admin);
        persistMembership(project, developer, "PENDING", admin);

        mockMvc.perform(post("/api/bugs").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createAssignedJson(uniqueCode(), project.getId(), developer.getId())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Assignee must be an active developer in this project."));
    }

    @Test
    void developerFromAnotherProjectIsRejected() throws Exception {
        User developer = TestUsers.persist(userRepository, passwordEncoder, "DEVELOPER");
        Project assignedProject = persistProject(admin);
        Project otherProject = persistProject(admin);
        persistMembership(otherProject, developer, "ACTIVE", admin);

        mockMvc.perform(post("/api/bugs").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createAssignedJson(uniqueCode(), assignedProject.getId(), developer.getId())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Assignee must be an active developer in this project."));
    }

    @Test
    void inactiveDeveloperIsRejected() throws Exception {
        User developer = TestUsers.persist(userRepository, passwordEncoder, "DEVELOPER", "INACTIVE", "Password123");
        Project project = persistProject(admin);
        persistMembership(project, developer, "ACTIVE", admin);

        mockMvc.perform(post("/api/bugs").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createAssignedJson(uniqueCode(), project.getId(), developer.getId())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Assignee must be an active user."));
    }

    @Test
    void removedMemberIsUnassigned() throws Exception {
        User developer = TestUsers.persist(userRepository, passwordEncoder, "DEVELOPER");
        Project project = persistProject(admin);
        persistMembership(project, developer, "ACTIVE", admin);
        String code = uniqueCode();
        createAssignedBug(code, project.getId(), developer.getId());

        mockMvc.perform(delete("/api/projects/" + project.getId() + "/members/" + developer.getId())
                        .with(TestUsers.session(admin)))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/bugs/" + code).with(TestUsers.session(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assigneeId").value(nullValue()));
    }

    @Test
    void adminCanListDevelopersOfAnyProject() throws Exception {
        User developer = TestUsers.persist(userRepository, passwordEncoder, "DEVELOPER");
        Project project = persistProject(admin);
        persistMembership(project, developer, "ACTIVE", admin);

        mockMvc.perform(get("/api/projects/" + project.getId() + "/developers").with(TestUsers.session(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id").value(hasItem(developer.getId().intValue())));
    }

    @Test
    void owningPmCanListDevelopersOfOwnProject() throws Exception {
        User pm = TestUsers.persist(userRepository, passwordEncoder, "PROJECT_MANAGER");
        User developer = TestUsers.persist(userRepository, passwordEncoder, "DEVELOPER");
        Project project = persistProject(pm);
        persistMembership(project, developer, "ACTIVE", pm);

        mockMvc.perform(get("/api/projects/" + project.getId() + "/developers").with(TestUsers.session(pm)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id").value(hasItem(developer.getId().intValue())));
    }

    @Test
    void otherPmCannotListDevelopersOfForeignProject() throws Exception {
        User owner = TestUsers.persist(userRepository, passwordEncoder, "PROJECT_MANAGER");
        User otherPm = TestUsers.persist(userRepository, passwordEncoder, "PROJECT_MANAGER");
        User developer = TestUsers.persist(userRepository, passwordEncoder, "DEVELOPER");
        Project project = persistProject(owner);
        persistMembership(project, developer, "ACTIVE", owner);

        mockMvc.perform(get("/api/projects/" + project.getId() + "/developers").with(TestUsers.session(otherPm)))
                .andExpect(status().isForbidden());
    }

    @Test
    void developerCannotAssignViaPatch() throws Exception {
        User developer = TestUsers.persist(userRepository, passwordEncoder, "DEVELOPER");
        Project project = persistProject(admin);
        persistMembership(project, developer, "ACTIVE", admin);
        String code = uniqueCode();
        createBug(code, project.getId());

        mockMvc.perform(patch("/api/bugs/" + code + "/assignee").with(TestUsers.session(developer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"assigneeId": %d}
                                """.formatted(developer.getId())))
                .andExpect(status().isForbidden());
    }

    @Test
    void qaCannotAssignViaPatch() throws Exception {
        User qa = TestUsers.persist(userRepository, passwordEncoder, "QA");
        User developer = TestUsers.persist(userRepository, passwordEncoder, "DEVELOPER");
        Project project = persistProject(admin);
        persistMembership(project, qa, "ACTIVE", admin);
        persistMembership(project, developer, "ACTIVE", admin);
        String code = uniqueCode();
        createBug(code, project.getId());

        mockMvc.perform(patch("/api/bugs/" + code + "/assignee").with(TestUsers.session(qa))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"assigneeId": %d}
                                """.formatted(developer.getId())))
                .andExpect(status().isForbidden());
    }

    @Test
    void owningPmCanAssignAndUnassignViaPatchWithHistory() throws Exception {
        User pm = TestUsers.persist(userRepository, passwordEncoder, "PROJECT_MANAGER");
        User developer = TestUsers.persist(userRepository, passwordEncoder, "DEVELOPER");
        Project project = persistProject(pm);
        persistMembership(project, developer, "ACTIVE", pm);
        String code = uniqueCode();
        createBug(code, project.getId());

        mockMvc.perform(patch("/api/bugs/" + code + "/assignee").with(TestUsers.session(pm))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"assigneeId": %d}
                                """.formatted(developer.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assigneeId").value(developer.getId()))
                .andExpect(jsonPath("$.code").value(code));

        mockMvc.perform(get("/api/bugs/" + code + "/history").with(TestUsers.session(pm)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].eventType").value(hasItem("ASSIGNED")))
                .andExpect(jsonPath("$[*].newValue").value(hasItem(developer.getUsername())));

        mockMvc.perform(patch("/api/bugs/" + code + "/assignee").with(TestUsers.session(pm))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"assigneeId": null}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assigneeId").value(nullValue()));
    }

    @Test
    void pmCannotAssignPendingDeveloperViaPatch() throws Exception {
        User pm = TestUsers.persist(userRepository, passwordEncoder, "PROJECT_MANAGER");
        User developer = TestUsers.persist(userRepository, passwordEncoder, "DEVELOPER");
        Project project = persistProject(pm);
        persistMembership(project, developer, "PENDING", pm);
        String code = uniqueCode();
        createBug(code, project.getId());

        mockMvc.perform(patch("/api/bugs/" + code + "/assignee").with(TestUsers.session(pm))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"assigneeId": %d}
                                """.formatted(developer.getId())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Assignee must be an active developer in this project."));
    }

    @Test
    void changingProjectRevalidatesAssignee() throws Exception {
        User developer = TestUsers.persist(userRepository, passwordEncoder, "DEVELOPER");
        Project original = persistProject(admin);
        Project next = persistProject(admin);
        persistMembership(original, developer, "ACTIVE", admin);
        String code = uniqueCode();
        createAssignedBug(code, original.getId(), developer.getId());

        mockMvc.perform(put("/api/bugs/" + code).with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateAssignedJson(next.getId(), developer.getId())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Assignee must be an active developer in this project."));
    }

    private void createBug(String code, Long projectId) throws Exception {
        mockMvc.perform(post("/api/bugs").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "code": "%s",
                                  "title": "Lifecycle bug",
                                  "projectId": %d,
                                  "priority": "HIGH",
                                  "severity": "MAJOR"
                                }
                                """.formatted(code, projectId)))
                .andExpect(status().isCreated());
    }

    private void createAssignedBug(String code, Long projectId, Long assigneeId) throws Exception {
        mockMvc.perform(post("/api/bugs").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createAssignedJson(code, projectId, assigneeId)))
                .andExpect(status().isCreated());
    }

    private void closeBug(String code) throws Exception {
        patchStatus(code, "IN_PROGRESS");
        patchStatus(code, "FIXED");
        patchStatus(code, "READY_FOR_QA");
        patchStatus(code, "VERIFIED");
        patchStatus(code, "CLOSED");
    }

    private void patchStatus(String code, String status) throws Exception {
        mockMvc.perform(patch("/api/bugs/" + code + "/status").with(TestUsers.session(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"%s"}
                                """.formatted(status)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(status));
    }

    private Project persistProject(User owner) {
        Project project = new Project();
        project.setCode("PRJ-" + uniqueSuffix());
        project.setName("Lifecycle Project");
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

    private static String createAssignedJson(String code, Long projectId, Long assigneeId) {
        return """
                {
                  "code": "%s",
                  "title": "Assigned bug",
                  "projectId": %d,
                  "assigneeId": %d,
                  "priority": "HIGH",
                  "severity": "MAJOR"
                }
                """.formatted(code, projectId, assigneeId);
    }

    private static String updateAssignedJson(Long projectId, Long assigneeId) {
        return """
                {
                  "title": "Assigned bug",
                  "description": "",
                  "projectId": %d,
                  "assigneeId": %d,
                  "priority": "HIGH",
                  "severity": "MAJOR"
                }
                """.formatted(projectId, assigneeId);
    }

    private static String uniqueCode() {
        return "BUG-LC-" + uniqueSuffix();
    }

    private static String uniqueSuffix() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }
}
