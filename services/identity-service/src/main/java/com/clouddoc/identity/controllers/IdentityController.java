package com.clouddoc.identity.controllers;

import com.clouddoc.identity.dto.AuthResponse;
import com.clouddoc.identity.dto.LoginRequest;
import com.clouddoc.identity.dto.RegisterRequest;
import com.clouddoc.identity.dto.UserProfileResponse;
import com.clouddoc.identity.services.IdentityService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class IdentityController {

    private final IdentityService identityService;

    public IdentityController(IdentityService identityService) {
        this.identityService = identityService;
    }

    @PostMapping("/auth/register")
    @ResponseStatus(HttpStatus.CREATED)
    public AuthResponse register(@Valid @RequestBody RegisterRequest request) {
        return identityService.register(request);
    }

    @PostMapping("/auth/login")
    public AuthResponse login(@Valid @RequestBody LoginRequest request) {
        return identityService.login(request);
    }

    @GetMapping("/users/me")
    public UserProfileResponse currentUser(@AuthenticationPrincipal Jwt jwt) {
        return identityService.getProfile(UUID.fromString(jwt.getSubject()));
    }
}
