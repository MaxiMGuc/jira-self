package com.defectflow.project;

import com.defectflow.security.AppUserDetails;
import com.defectflow.support.TestUsers;
import com.defectflow.user.User;
import com.defectflow.user.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@Transactional
class ProjectServiceTest {

    @Autowired
    private ProjectService projectService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @BeforeEach
    void authenticateAdmin() {
        User admin = TestUsers.persist(userRepository, passwordEncoder, "ADMIN");
        AppUserDetails details = new AppUserDetails(admin);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(details, details.getPassword(), details.getAuthorities())
        );
    }

    @AfterEach
    void clearSecurity() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void createsAndRetrievesProjectAgainstPostgres() {
        String code = uniqueCode();

        Project toCreate = new Project();
        toCreate.setCode(code);
        toCreate.setName("Integration Test Project");

        Project saved = projectService.create(toCreate, null);

        assertNotNull(saved.getId(), "PostgreSQL should generate the project id");
        assertEquals(code, saved.getCode());
        assertEquals("Integration Test Project", saved.getName());
        assertEquals("", saved.getDescription());
        assertEquals("ACTIVE", saved.getStatus());

        Optional<Project> found = projectService.findVisibleById(saved.getId());
        assertTrue(found.isPresent());
        assertEquals(saved.getId(), found.get().getId());
        assertEquals(code, found.get().getCode());

        boolean listed = projectService.findVisible().stream()
                .anyMatch(project -> saved.getId().equals(project.getId()));
        assertTrue(listed, "Saved project should appear in findVisible()");

        Optional<Project> missing = projectService.findVisibleById(Long.MAX_VALUE);
        assertTrue(missing.isEmpty());
        assertFalse(projectService.findVisibleById(null).isPresent());
    }

    private static String uniqueCode() {
        return "IT-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }
}
