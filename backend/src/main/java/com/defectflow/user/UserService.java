package com.defectflow.user;

import com.defectflow.security.ForbiddenException;
import com.defectflow.user.repository.UserRepository;
import jakarta.persistence.EntityManager;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

@Service
@Transactional
public class UserService {

    private static final Set<String> ALLOWED_ROLES = Set.of("ADMIN", "PROJECT_MANAGER", "QA", "DEVELOPER");
    private static final String INITIAL_STATUS = "ACTIVE";
    private static final long FIRST_USER_NUMBER = 1001;
    private static final int MIN_PASSWORD_LENGTH = 8;
    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    private final UserRepository userRepository;
    private final EntityManager entityManager;
    private final PasswordEncoder passwordEncoder;

    public UserService(
            UserRepository userRepository,
            EntityManager entityManager,
            PasswordEncoder passwordEncoder
    ) {
        this.userRepository = userRepository;
        this.entityManager = entityManager;
        this.passwordEncoder = passwordEncoder;
    }

    public User create(User user, String rawPassword) {
        if (user == null) {
            throw new IllegalArgumentException("User is required.");
        }

        String username = requireText(user.getUsername(), "Username is required.");
        String fullName = requireText(user.getFullName(), "Full name is required.");
        String email = requireEmail(user.getEmail());
        String password = requirePassword(rawPassword);
        String role = requireRole(user.getRole());

        if (userRepository.existsByUsernameIgnoreCase(username)) {
            throw new IllegalArgumentException("A user with this username already exists.");
        }
        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw new IllegalArgumentException("A user with this email already exists.");
        }

        user.setId(null);
        user.setCode(generateCode());
        user.setUsername(username);
        user.setFullName(fullName);
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(password));
        user.setRole(role);
        user.setStatus(INITIAL_STATUS);

        User saved = userRepository.save(user);
        userRepository.flush();
        entityManager.refresh(saved);
        return saved;
    }

    @Transactional(readOnly = true)
    public List<User> findAll() {
        return userRepository.findAll();
    }

    @Transactional(readOnly = true)
    public Optional<User> findById(Long id) {
        if (id == null) {
            return Optional.empty();
        }
        return userRepository.findById(id);
    }

    @Transactional(readOnly = true)
    public List<User> searchInvitees(String query) {
        return userRepository.searchActiveByRoles(requireSearchQuery(query), List.of("QA", "DEVELOPER"));
    }

    @Transactional(readOnly = true)
    public List<User> searchDirectory(String query) {
        return userRepository.searchAll(requireSearchQuery(query));
    }

    public Optional<User> changeRole(Long id, String role, User actor) {
        User user = findById(id).orElse(null);
        if (user == null) {
            return Optional.empty();
        }
        String nextRole = requireRole(role);
        if ("ADMIN".equals(user.getRole())
                && !"ADMIN".equals(nextRole)
                && !hasAnotherActiveAdmin(user.getId())) {
            throw new ForbiddenException("The last administrator cannot lose the ADMIN role.");
        }
        if (actor.getId().equals(user.getId()) && !nextRole.equals(user.getRole())) {
            throw new ForbiddenException("You cannot change your own role.");
        }
        user.setRole(nextRole);
        user.setUpdatedAt(Instant.now());
        return Optional.of(persist(user));
    }

    public Optional<User> changeStatus(Long id, String status, User actor) {
        User user = findById(id).orElse(null);
        if (user == null) {
            return Optional.empty();
        }
        String nextStatus = requireStatus(status);
        if ("INACTIVE".equals(nextStatus)
                && "ADMIN".equals(user.getRole())
                && !hasAnotherActiveAdmin(user.getId())) {
            throw new ForbiddenException("The last administrator cannot be deactivated.");
        }
        if (actor.getId().equals(user.getId()) && "INACTIVE".equals(nextStatus)) {
            throw new ForbiddenException("You cannot deactivate your own account.");
        }
        user.setStatus(nextStatus);
        user.setUpdatedAt(Instant.now());
        return Optional.of(persist(user));
    }

    public boolean passwordMatches(User user, String rawPassword) {
        return passwordEncoder.matches(rawPassword, user.getPasswordHash());
    }

    private boolean hasAnotherActiveAdmin(Long excludedId) {
        return userRepository.findAll().stream()
                .anyMatch(item -> "ADMIN".equals(item.getRole())
                        && "ACTIVE".equals(item.getStatus())
                        && !item.getId().equals(excludedId));
    }

    private User persist(User user) {
        User saved = userRepository.save(user);
        userRepository.flush();
        entityManager.refresh(saved);
        return saved;
    }

    private static String requireSearchQuery(String query) {
        String normalized = query == null ? "" : query.trim();
        if (normalized.length() < 2) {
            throw new IllegalArgumentException("Enter at least 2 characters to search.");
        }
        return normalized;
    }

    private String generateCode() {
        long nextNumber = FIRST_USER_NUMBER;
        String code = "user-" + nextNumber;
        while (userRepository.existsByCode(code)) {
            nextNumber++;
            code = "user-" + nextNumber;
        }
        return code;
    }

    private static String requireRole(String role) {
        String normalized = trimToNull(role);
        if (normalized == null || !ALLOWED_ROLES.contains(normalized)) {
            throw new IllegalArgumentException(
                    "User role must be ADMIN, PROJECT_MANAGER, QA, or DEVELOPER."
            );
        }
        return normalized;
    }

    private static String requireStatus(String status) {
        String normalized = trimToNull(status);
        if (!"ACTIVE".equals(normalized) && !"INACTIVE".equals(normalized)) {
            throw new IllegalArgumentException("User status must be ACTIVE or INACTIVE.");
        }
        return normalized;
    }

    private static String requirePassword(String password) {
        String normalized = requireText(password, "Password is required.");
        if (normalized.length() < MIN_PASSWORD_LENGTH) {
            throw new IllegalArgumentException("Password must be at least 8 characters.");
        }
        return normalized;
    }

    private static String requireEmail(String email) {
        String normalized = requireText(email, "Email is required.");
        if (!EMAIL_PATTERN.matcher(normalized).matches()) {
            throw new IllegalArgumentException("Email format is invalid.");
        }
        return normalized;
    }

    private static String requireText(String value, String message) {
        String normalized = trimToNull(value);
        if (normalized == null) {
            throw new IllegalArgumentException(message);
        }
        return normalized;
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
