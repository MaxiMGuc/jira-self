package com.defectflow.auth;

import com.defectflow.auth.AuthDtos.AuthUserResponse;
import com.defectflow.auth.AuthDtos.LoginRequest;
import com.defectflow.auth.AuthDtos.RegisterRequest;
import com.defectflow.security.AppUserDetails;
import com.defectflow.security.CurrentUserService;
import com.defectflow.user.User;
import com.defectflow.user.UserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.stereotype.Service;

import java.util.Set;

@Service
public class AuthService {

    private static final Set<String> PUBLIC_ROLES = Set.of("QA", "DEVELOPER", "PROJECT_MANAGER");
    private static final int MIN_PASSWORD_LENGTH = 8;

    private final UserService userService;
    private final AuthenticationManager authenticationManager;
    private final CurrentUserService currentUserService;
    private final SessionAuthenticationStrategy sessionAuthenticationStrategy;
    private final SecurityContextRepository securityContextRepository = new HttpSessionSecurityContextRepository();

    public AuthService(
            UserService userService,
            AuthenticationManager authenticationManager,
            CurrentUserService currentUserService,
            SessionAuthenticationStrategy sessionAuthenticationStrategy
    ) {
        this.userService = userService;
        this.authenticationManager = authenticationManager;
        this.currentUserService = currentUserService;
        this.sessionAuthenticationStrategy = sessionAuthenticationStrategy;
    }

    public AuthUserResponse register(RegisterRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Registration is required.");
        }
        if (request.password() == null || request.password().length() < MIN_PASSWORD_LENGTH) {
            throw new IllegalArgumentException("Password must be at least 8 characters.");
        }
        if (request.confirmPassword() == null || !request.password().equals(request.confirmPassword())) {
            throw new IllegalArgumentException("Password confirmation does not match.");
        }
        String role = request.role() == null ? "" : request.role().trim();
        if ("ADMIN".equals(role) || !PUBLIC_ROLES.contains(role)) {
            throw new IllegalArgumentException("Role must be QA, DEVELOPER, or PROJECT_MANAGER.");
        }

        User user = new User();
        user.setFullName(request.fullName());
        user.setUsername(request.username());
        user.setEmail(request.email());
        user.setRole(role);
        return AuthUserResponse.from(userService.create(user, request.password()));
    }

    public AuthUserResponse login(LoginRequest request, HttpServletRequest httpRequest, HttpServletResponse httpResponse) {
        if (request == null || isBlank(request.identifier()) || isBlank(request.password())) {
            throw new IllegalArgumentException("Username and password are required.");
        }
        try {
            Authentication authentication = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(request.identifier().trim(), request.password())
            );
            httpRequest.getSession(true);
            httpRequest.changeSessionId();
            sessionAuthenticationStrategy.onAuthentication(authentication, httpRequest, httpResponse);
            SecurityContext context = SecurityContextHolder.createEmptyContext();
            context.setAuthentication(authentication);
            SecurityContextHolder.setContext(context);
            securityContextRepository.saveContext(context, httpRequest, httpResponse);
            AppUserDetails details = (AppUserDetails) authentication.getPrincipal();
            return AuthUserResponse.from(details.getUser());
        } catch (DisabledException | LockedException exception) {
            throw new IllegalArgumentException("This account is inactive.");
        } catch (BadCredentialsException exception) {
            throw new IllegalArgumentException("Invalid username or password.");
        }
    }

    public AuthUserResponse me() {
        return AuthUserResponse.from(currentUserService.requireUser());
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
