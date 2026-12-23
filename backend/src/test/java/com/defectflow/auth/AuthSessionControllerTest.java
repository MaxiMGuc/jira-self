package com.defectflow.auth;

import com.defectflow.support.TestUsers;
import com.defectflow.user.User;
import com.defectflow.user.repository.UserRepository;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AuthSessionControllerTest {

    private static final String PASSWORD = "Password123";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void loginRotatesSessionIdAndOldSessionStaysAnonymous() throws Exception {
        User user = TestUsers.persist(userRepository, passwordEncoder, "QA", "ACTIVE", PASSWORD);
        MockHttpSession preLoginSession = new MockHttpSession();
        String oldSessionId = preLoginSession.getId();

        MvcResult login = mockMvc.perform(post("/api/auth/login")
                        .session(preLoginSession)
                        .cookie(new Cookie("JSESSIONID", oldSessionId))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson(user.getUsername())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value(user.getUsername()))
                .andReturn();

        MockHttpSession authenticatedSession = (MockHttpSession) login.getRequest().getSession(false);
        assertNotNull(authenticatedSession);
        assertNotEquals(oldSessionId, authenticatedSession.getId());

        mockMvc.perform(get("/api/auth/me").session(authenticatedSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value(user.getUsername()));

        mockMvc.perform(get("/api/auth/me").session(new MockHttpSession(null, oldSessionId)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void csrfStillRequiredAfterLoginAndLogoutInvalidatesSession() throws Exception {
        User user = TestUsers.persist(userRepository, passwordEncoder, "QA", "ACTIVE", PASSWORD);
        MockHttpSession preLoginSession = new MockHttpSession();
        String oldSessionId = preLoginSession.getId();

        mockMvc.perform(get("/api/auth/csrf"))
                .andExpect(status().isNoContent());

        MvcResult login = mockMvc.perform(post("/api/auth/login")
                        .session(preLoginSession)
                        .cookie(new Cookie("JSESSIONID", oldSessionId))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson(user.getUsername())))
                .andExpect(status().isOk())
                .andReturn();

        MockHttpSession authenticatedSession = (MockHttpSession) login.getRequest().getSession(false);
        assertNotNull(authenticatedSession);
        assertNotEquals(oldSessionId, authenticatedSession.getId());

        mockMvc.perform(get("/api/auth/me").session(authenticatedSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value(user.getUsername()));

        mockMvc.perform(post("/api/auth/logout").session(authenticatedSession))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/auth/logout").session(authenticatedSession).with(csrf()))
                .andExpect(status().isNoContent());

        assertTrue(authenticatedSession.isInvalid());
        mockMvc.perform(get("/api/auth/me").session(new MockHttpSession()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void loginWithoutCsrfIsForbidden() throws Exception {
        User user = TestUsers.persist(userRepository, passwordEncoder, "QA", "ACTIVE", PASSWORD);

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson(user.getUsername())))
                .andExpect(status().isForbidden());
    }

    private static String loginJson(String username) {
        return """
                {"identifier":"%s","password":"%s"}
                """.formatted(username, PASSWORD);
    }
}
