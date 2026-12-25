package com.clouddoc.identity.services;

import com.clouddoc.identity.dto.UserProfileResponse.CompanyMembershipResponse;
import com.clouddoc.identity.entities.UserAccount;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

@Service
public class JwtTokenService {

    private static final Duration TOKEN_LIFETIME = Duration.ofMinutes(15);

    private final JwtEncoder jwtEncoder;
    private final String issuer;
    private final String keyId;

    public JwtTokenService(
            JwtEncoder jwtEncoder,
            @Value("${security.jwt.issuer}") String issuer,
            @Value("${security.jwt.key-id}") String keyId
    ) {
        this.jwtEncoder = jwtEncoder;
        this.issuer = issuer;
        this.keyId = keyId;
    }

    public String createToken(UserAccount user, List<CompanyMembershipResponse> memberships) {
        Instant issuedAt = Instant.now();
        List<Map<String, String>> membershipClaims = memberships.stream()
                .map(membership -> Map.of(
                        "companyId", membership.companyId().toString(),
                        "role", membership.role().name()))
                .toList();

        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .issuedAt(issuedAt)
                .expiresAt(issuedAt.plus(TOKEN_LIFETIME))
                .subject(user.getId().toString())
                .claim("email", user.getEmail())
                .claim("memberships", membershipClaims)
                .build();

        JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256).keyId(keyId).build();
        return jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    public long expiresInSeconds() {
        return TOKEN_LIFETIME.toSeconds();
    }
}
