package com.resumescreening.service;

import com.resumescreening.model.User;
import com.resumescreening.repository.UserRepository;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

@Component
public class CurrentUser {
    private final UserRepository users;
    public CurrentUser(UserRepository users) { this.users = users; }
    public User require() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getPrincipal()))
            throw new IllegalStateException("Authentication required");
        return users.findByEmail(auth.getName()).orElseThrow(() -> new IllegalStateException("Account not found"));
    }
}
