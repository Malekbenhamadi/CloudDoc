package com.clouddoc.identity;

import com.clouddoc.identity.dto.LoginRequest;
import com.clouddoc.identity.dto.RegisterRequest;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class IdentityServiceApplicationTests {

    private static final KeyPair TEST_KEY_PAIR = createTestKeyPair();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JwtEncoder jwtEncoder;

    @DynamicPropertySource
    static void jwtKeyProperties(DynamicPropertyRegistry registry) {
        registry.add("security.jwt.private-key", () ->
                Base64.getEncoder().encodeToString(TEST_KEY_PAIR.getPrivate().getEncoded()));
        registry.add("security.jwt.public-key", () ->
                Base64.getEncoder().encodeToString(TEST_KEY_PAIR.getPublic().getEncoded()));
    }

    @Test
    void healthEndpointReportsServiceUp() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void registrationCreatesCompanyAdminAndAuthenticatedProfile() throws Exception {
        String email = uniqueEmail();
        String token = register(email, "Northwind").get("accessToken").asText();

        mockMvc.perform(get("/api/v1/users/me")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.memberships.length()").value(1))
                .andExpect(jsonPath("$.memberships[0].companyName").value("Northwind"))
                .andExpect(jsonPath("$.memberships[0].role").value("COMPANY_ADMIN"));
    }

    @Test
    void profileOnlyReturnsMembershipsForAuthenticatedUser() throws Exception {
        String firstEmail = uniqueEmail();
        String secondEmail = uniqueEmail();
        String firstToken = register(firstEmail, "First company").get("accessToken").asText();
        register(secondEmail, "Second company");

        mockMvc.perform(get("/api/v1/users/me")
                        .header("Authorization", "Bearer " + firstToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(firstEmail))
                .andExpect(jsonPath("$.memberships.length()").value(1))
                .andExpect(jsonPath("$.memberships[0].companyName").value("First company"));
    }

    @Test
    void loginIssuesUsableTokenAndRejectsIncorrectPassword() throws Exception {
        String email = uniqueEmail();
        String password = "correct horse battery";
        register(email, "Login company", password);

        MvcResult loginResult = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new LoginRequest(email, password))))
                .andExpect(status().isOk())
                .andReturn();
        String token = objectMapper.readTree(loginResult.getResponse().getContentAsString())
                .get("accessToken")
                .asText();

        mockMvc.perform(get("/api/v1/users/me")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email));

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new LoginRequest(email, "incorrect password"))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void registrationRejectsDuplicateEmail() throws Exception {
        String email = uniqueEmail();
        register(email, "First company");

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new RegisterRequest(email, "correct horse battery", "Another company"))))
                .andExpect(status().isConflict());
    }

    @Test
    void profileRequiresAuthentication() throws Exception {
        mockMvc.perform(get("/api/v1/users/me"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void publishedJwksVerifiesTokensAndRejectsInvalidTokens() throws Exception {
        String validToken = register(uniqueEmail(), "JWKS company").get("accessToken").asText();
        JsonNode publishedJwks = objectMapper.readTree(mockMvc.perform(get("/.well-known/jwks.json"))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString());
        JsonNode publishedKey = publishedJwks.path("keys").get(0);

        assertEquals("RSA", publishedKey.path("kty").asText());
        assertEquals("RS256", publishedKey.path("alg").asText());
        assertEquals("sig", publishedKey.path("use").asText());
        assertEquals("test-key-1", publishedKey.path("kid").asText());
        assertFalse(publishedKey.has("d"));
        assertFalse(publishedKey.has("p"));
        assertFalse(publishedKey.has("q"));
        assertFalse(publishedKey.has("dp"));
        assertFalse(publishedKey.has("dq"));
        assertFalse(publishedKey.has("qi"));

        JwtDecoder publicKeyDecoder = decoderFrom(publishedJwks);
        assertEquals("https://identity.clouddoc.local", publicKeyDecoder.decode(validToken).getIssuer().toString());
        assertThrows(JwtException.class, () -> publicKeyDecoder.decode(tamperSignature(validToken)));
        assertThrows(JwtException.class, () -> publicKeyDecoder.decode(createToken(
                "https://identity.clouddoc.local",
                Instant.now().minusSeconds(120),
                Instant.now().minusSeconds(60))));
        assertThrows(JwtException.class, () -> publicKeyDecoder.decode(createToken(
                "untrusted-issuer",
                Instant.now().minusSeconds(1),
                Instant.now().plusSeconds(60))));
    }

    private JsonNode register(String email, String companyName) throws Exception {
        return register(email, companyName, "correct horse battery");
    }

    private JsonNode register(String email, String companyName, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new RegisterRequest(email, password, companyName))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private String uniqueEmail() {
        return UUID.randomUUID() + "@example.test";
    }

    private JwtDecoder decoderFrom(JsonNode jwksJson) throws Exception {
        RSAKey publicKey = (RSAKey) JWKSet.parse(jwksJson.toString()).getKeys().get(0);
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withPublicKey(publicKey.toRSAPublicKey())
                .signatureAlgorithm(SignatureAlgorithm.RS256)
                .build();
        decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer("https://identity.clouddoc.local"));
        return decoder;
    }

    private String createToken(String issuer, Instant issuedAt, Instant expiresAt) {
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .subject(UUID.randomUUID().toString())
                .issuedAt(issuedAt)
                .expiresAt(expiresAt)
                .build();
        JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256).keyId("test-key-1").build();
        return jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    private String tamperSignature(String token) {
        String[] parts = token.split("\\.");
        String signature = parts[2];
        String changedFirstCharacter = signature.charAt(0) == 'A' ? "B" : "A";
        return parts[0] + "." + parts[1] + "." + changedFirstCharacter + signature.substring(1);
    }

    private static KeyPair createTestKeyPair() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return generator.generateKeyPair();
        } catch (GeneralSecurityException exception) {
            throw new ExceptionInInitializerError(exception);
        }
    }

}
