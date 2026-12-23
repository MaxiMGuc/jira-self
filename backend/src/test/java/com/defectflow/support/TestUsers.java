package com.defectflow.support;

import com.defectflow.security.AppUserDetails;
import com.defectflow.user.User;
import com.defectflow.user.repository.UserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.UUID;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

public final class TestUsers {

    private TestUsers() {
    }

    public static User persist(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            String role
    ) {
        return persist(userRepository, passwordEncoder, role, "ACTIVE", "Password123");
    }

    public static User persist(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            String role,
            String status,
            String rawPassword
    ) {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        User user = new User();
        user.setCode("user-" + suffix);
        user.setUsername("u_" + suffix);
        user.setFullName("Test " + role + " " + suffix);
        user.setEmail("u_" + suffix + "@example.test");
        user.setPasswordHash(passwordEncoder.encode(rawPassword));
        user.setRole(role);
        user.setStatus(status);
        return userRepository.saveAndFlush(user);
    }

    public static RequestPostProcessor session(User user) {
        return request -> {
            user(new AppUserDetails(user)).postProcessRequest(request);
            csrf().postProcessRequest(request);
            return request;
        };
    }
}
