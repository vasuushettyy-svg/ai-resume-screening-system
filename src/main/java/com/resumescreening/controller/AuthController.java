package com.resumescreening.controller;

import com.resumescreening.dto.LoginRequest;
import com.resumescreening.dto.RegisterRequest;
import com.resumescreening.model.User;
import com.resumescreening.repository.UserRepository;
import com.resumescreening.service.LegacyDataClaim;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.transaction.annotation.Transactional;
import java.util.Map;
import java.util.Locale;
import java.nio.charset.StandardCharsets;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final AuthenticationManager authenticationManager;
    private final LegacyDataClaim legacyDataClaim;

    public AuthController(UserRepository users, PasswordEncoder encoder, AuthenticationManager authenticationManager, LegacyDataClaim legacyDataClaim) {
        this.users = users; this.encoder = encoder; this.authenticationManager = authenticationManager; this.legacyDataClaim = legacyDataClaim;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Map<String, Object> register(@Valid @RequestBody RegisterRequest request) {
        validateBcryptPasswordLength(request.password());
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        if (users.existsByEmail(email)) throw new ResponseStatusException(HttpStatus.CONFLICT, "An account with this email already exists");
        if (users.existsByUsernameIgnoreCase(request.username())) throw new ResponseStatusException(HttpStatus.CONFLICT, "This username is already taken");
        User user = new User(); user.setName(request.username()); user.setUsername(request.username()); user.setEmail(email);
        user.setPasswordHash(encoder.encode(request.password())); users.save(user);
        if (users.count() == 1) {
            // Preserve records from the application's previous single-user version.
            // Only the first registered account can claim these legacy rows.
            // Repositories are injected through the migration helper below.
            legacyDataClaim.claim(user);
        }
        return userResponse(user);
    }

    @PostMapping("/login")
    public Map<String, Object> login(@Valid @RequestBody LoginRequest request, HttpServletRequest servletRequest) {
        validateBcryptPasswordLength(request.password());
        String identifier = request.identifier().trim();
        if (identifier.contains("@")) identifier = identifier.toLowerCase(Locale.ROOT);
        Authentication authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(identifier, request.password()));
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication); SecurityContextHolder.setContext(context);
        var session = servletRequest.getSession(true);
        if (!session.isNew()) servletRequest.changeSessionId();
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, context);
        User user = users.findByEmail(authentication.getName()).orElseThrow();
        return userResponse(user);
    }

    private void validateBcryptPasswordLength(String password) {
        if (password.getBytes(StandardCharsets.UTF_8).length > 72)
            throw new IllegalArgumentException("Password must be no longer than 72 UTF-8 bytes.");
    }

    @GetMapping("/me")
    public Map<String, Object> me(Authentication authentication) {
        User user = users.findByEmail(authentication.getName()).orElseThrow();
        return userResponse(user);
    }

    private Map<String, Object> userResponse(User user) {
        String displayName = user.getUsername() != null ? user.getUsername() : user.getName();
        return Map.of("id", user.getId(), "name", displayName, "username", displayName, "email", user.getEmail());
    }
}
