package com.clouddoc.identity.dto;

import java.util.UUID;

public record AuthResponse(
        UUID userId,
        String email,
        String accessToken,
        String tokenType,
        long expiresIn
) {
}
