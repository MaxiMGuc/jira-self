package com.defectflow.user;

import com.defectflow.user.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

@Component
public class AdminBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);

    private final UserRepository userRepository;
    private final UserService userService;
    private final Environment environment;

    public AdminBootstrap(UserRepository userRepository, UserService userService, Environment environment) {
        this.userRepository = userRepository;
        this.userService = userService;
        this.environment = environment;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (userRepository.existsByRoleAndStatus("ADMIN", "ACTIVE")
                || userRepository.countByRole("ADMIN") > 0) {
            log.info("Administrator account already exists. Bootstrap skipped.");
            return;
        }

        String username = trimToNull(environment.getProperty("APP_ADMIN_USERNAME"));
        String fullName = trimToNull(environment.getProperty("APP_ADMIN_FULL_NAME"));
        String email = trimToNull(environment.getProperty("APP_ADMIN_EMAIL"));
        String password = trimToNull(environment.getProperty("APP_ADMIN_PASSWORD"));

        if (username == null || fullName == null || email == null || password == null) {
            log.warn("No administrator exists. Set APP_ADMIN_USERNAME, APP_ADMIN_FULL_NAME, APP_ADMIN_EMAIL and APP_ADMIN_PASSWORD to create one.");
            return;
        }

        User admin = new User();
        admin.setUsername(username);
        admin.setFullName(fullName);
        admin.setEmail(email);
        admin.setRole("ADMIN");
        userService.create(admin, password);
        log.info("Created the first administrator account '{}'.", username);
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
