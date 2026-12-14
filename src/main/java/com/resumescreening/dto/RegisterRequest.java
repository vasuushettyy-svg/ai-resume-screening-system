package com.resumescreening.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Pattern;

public record RegisterRequest(@NotBlank @Size(min = 3, max = 30)
                              @Pattern(regexp = "^[A-Za-z0-9_]{3,30}$", message = "Username may contain only letters, numbers, and underscores") String username,
                              @NotBlank @Email @Size(max = 254) String email,
                              @NotBlank @Size(min = 8, max = 72) String password) {}
