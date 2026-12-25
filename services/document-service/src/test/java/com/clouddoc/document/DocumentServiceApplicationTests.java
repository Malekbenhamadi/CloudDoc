package com.clouddoc.document;

import com.clouddoc.contracts.events.DocumentUploadedEvent;
import com.clouddoc.document.dto.CreateDocumentRequest;
import com.clouddoc.document.entities.DocumentOutboxEvent;
import com.clouddoc.document.entities.DocumentStatus;
import com.clouddoc.document.entities.DocumentType;
import com.clouddoc.document.messaging.OutboxMessageSender;
import com.clouddoc.document.repositories.DocumentOutboxEventRepository;
import com.clouddoc.document.services.DocumentOutboxPublisher;
import com.clouddoc.document.storage.DocumentObjectStorage;
import com.clouddoc.document.storage.PresignedUpload;
import com.clouddoc.document.storage.StoredObjectMetadata;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(DocumentServiceApplicationTests.TestStorageConfiguration.class)
class DocumentServiceApplicationTests {

    private static final String ISSUER = "https://identity.clouddoc.local";
    private static final String KEY_ID = "identity-test-key";
    private static final TestIdentity TEST_IDENTITY = createTestIdentity();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtDecoder jwtDecoder;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private FakeDocumentObjectStorage fakeObjectStorage;

    @Autowired
    private DocumentOutboxEventRepository outboxEventRepository;

    @Autowired
    private DocumentOutboxPublisher documentOutboxPublisher;

    @Autowired
    private FakeOutboxMessageSender fakeOutboxMessageSender;

    @BeforeEach
    void clearOutboxTestState() {
        outboxEventRepository.deleteAll();
        fakeOutboxMessageSender.clear();
    }

    @DynamicPropertySource
    static void jwksProperties(DynamicPropertyRegistry registry) {
        registry.add("security.jwt.jwk-set-uri", () -> "http://127.0.0.1:"
                + TEST_IDENTITY.jwksServer().getAddress().getPort() + "/.well-known/jwks.json");
        registry.add("security.jwt.issuer", () -> ISSUER);
    }

    @AfterAll
    static void stopJwksServer() {
        TEST_IDENTITY.jwksServer().stop(0);
    }

    @Test
    void healthEndpointReportsServiceUp() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void acceptsIdentityTokenUsingRemotePublicJwks() {
        String token = createToken(ISSUER, Instant.now().minusSeconds(1), Instant.now().plusSeconds(60));

        assertEquals("document-service-test-user", jwtDecoder.decode(token).getSubject());
    }

    @Test
    void rejectsExpiredWrongIssuerAndWrongSignatureTokens() {
        assertThrows(JwtException.class, () -> jwtDecoder.decode(createToken(
                ISSUER,
                Instant.now().minusSeconds(120),
                Instant.now().minusSeconds(60))));
        assertThrows(JwtException.class, () -> jwtDecoder.decode(createToken(
                "https://untrusted.example",
                Instant.now().minusSeconds(1),
                Instant.now().plusSeconds(60))));

        String token = createToken(ISSUER, Instant.now().minusSeconds(1), Instant.now().plusSeconds(60));
        String[] parts = token.split("\\.");
        String signature = parts[2];
        String changedFirstCharacter = signature.charAt(0) == 'A' ? "B" : "A";
        String tamperedToken = parts[0] + "." + parts[1] + "." + changedFirstCharacter + signature.substring(1);
        assertThrows(JwtException.class, () -> jwtDecoder.decode(tamperedToken));
    }

    @Test
    void companyMemberCanCreateListAndRetrieveDocumentMetadata() throws Exception {
        UUID companyId = UUID.randomUUID();
        String token = createCompanyToken(companyId, "EMPLOYEE");

        JsonNode createdDocument = createDocument(companyId, token, "invoice.pdf");
        UUID documentId = UUID.fromString(createdDocument.path("id").asText());

        mockMvc.perform(get(documentPath(companyId) + "/" + documentId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.companyId").value(companyId.toString()))
                .andExpect(jsonPath("$.originalFilename").value("invoice.pdf"))
                .andExpect(jsonPath("$.mimeType").value("application/pdf"))
                .andExpect(jsonPath("$.documentType").value("INVOICE"))
                .andExpect(jsonPath("$.status").value("REGISTERED"));

        mockMvc.perform(get(documentPath(companyId))
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(documentId.toString()));
    }

    @Test
    void listFiltersDocumentsByDateStatusAndType() throws Exception {
        UUID companyId = UUID.randomUUID();
        String adminToken = createCompanyToken(companyId, "COMPANY_ADMIN");
        initiateUpload(companyId, adminToken, "invoice.pdf");
        JsonNode receipt = initiateUpload(companyId, adminToken, "receipt.pdf", DocumentType.RECEIPT).path("document");
        java.time.LocalDate today = java.time.LocalDate.now(java.time.ZoneOffset.UTC);

        mockMvc.perform(get(documentPath(companyId))
                        .param("from", today.toString())
                        .param("to", today.toString())
                        .param("status", DocumentStatus.REGISTERED.name())
                        .param("type", DocumentType.RECEIPT.name())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(receipt.path("id").asText()));

        mockMvc.perform(get(documentPath(companyId))
                        .param("from", today.toString())
                        .param("to", today.minusDays(1).toString())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isBadRequest());
    }

    @Test
    void uploadMustExistAndMatchMetadataBeforeItCanBeCompleted() throws Exception {
        UUID companyId = UUID.randomUUID();
        String token = createCompanyToken(companyId, "EMPLOYEE");
        JsonNode upload = initiateUpload(companyId, token, "invoice.pdf");
        JsonNode document = upload.path("document");
        UUID documentId = UUID.fromString(document.path("id").asText());
        String uploadUrl = upload.path("uploadUrl").asText();

        assertEquals("application/pdf", upload.path("requiredHeaders").path("content-type").asText());
        assertEquals("2048", upload.path("requiredHeaders").path("content-length").asText());
        assertEquals("*", upload.path("requiredHeaders").path("if-none-match").asText());
        mockMvc.perform(post(documentPath(companyId) + "/" + documentId + "/complete-upload")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isConflict());
        assertEquals(0, outboxEventRepository.countByDocumentId(documentId));

        fakeObjectStorage.upload(uploadUrl, new StoredObjectMetadata(2048, "application/pdf"));
        mockMvc.perform(post(documentPath(companyId) + "/" + documentId + "/complete-upload")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UPLOADED"));

        mockMvc.perform(post(documentPath(companyId) + "/" + documentId + "/complete-upload")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UPLOADED"));

        assertEquals(1, outboxEventRepository.countByDocumentId(documentId));
        assertTrue(documentOutboxPublisher.publishNext());
        assertEquals(1, fakeOutboxMessageSender.messages().size());
        DocumentUploadedEvent event = objectMapper.readValue(
                fakeOutboxMessageSender.messages().get(0),
                DocumentUploadedEvent.class);
        assertEquals(documentId, event.documentId());
        assertEquals(companyId, event.companyId());
        assertEquals(DocumentUploadedEvent.DOCUMENT_UPLOADED, event.eventType());
        DocumentOutboxEvent publishedEvent = outboxEventRepository.findAll().stream()
                .filter(outboxEvent -> outboxEvent.getDocumentId().equals(documentId))
                .findFirst()
                .orElseThrow();
        assertNotNull(publishedEvent.getPublishedAt());
        assertFalse(documentOutboxPublisher.publishNext());
    }

    @Test
    void uploadedDocumentCanBeDownloadedThroughShortLivedUrl() throws Exception {
        UUID companyId = UUID.randomUUID();
        String token = createCompanyToken(companyId, "EMPLOYEE");
        JsonNode upload = initiateUpload(companyId, token, "download.pdf");
        UUID documentId = UUID.fromString(upload.path("document").path("id").asText());
        String uploadUrl = upload.path("uploadUrl").asText();

        mockMvc.perform(get(documentPath(companyId) + "/" + documentId + "/download")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isConflict());

        fakeObjectStorage.upload(uploadUrl, new StoredObjectMetadata(2048, "application/pdf"));
        mockMvc.perform(post(documentPath(companyId) + "/" + documentId + "/complete-upload")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());

        mockMvc.perform(get(documentPath(companyId) + "/" + documentId + "/download")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.downloadUrl").value(org.hamcrest.Matchers.startsWith("https://s3.test/download/")))
                .andExpect(jsonPath("$.expiresAt").isNotEmpty());
    }

    @Test
    void documentDeletionIsAdminOnlyAndRemovesTheStoredObjectAndMetadata() throws Exception {
        UUID companyId = UUID.randomUUID();
        String adminToken = createCompanyToken(companyId, "COMPANY_ADMIN");
        JsonNode upload = initiateUpload(companyId, adminToken, "delete.pdf");
        UUID documentId = UUID.fromString(upload.path("document").path("id").asText());
        String uploadUrl = upload.path("uploadUrl").asText();
        fakeObjectStorage.upload(uploadUrl, new StoredObjectMetadata(2048, "application/pdf"));
        mockMvc.perform(post(documentPath(companyId) + "/" + documentId + "/complete-upload")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());

        mockMvc.perform(delete(documentPath(companyId) + "/" + documentId)
                        .header("Authorization", "Bearer " + createCompanyToken(companyId, "EMPLOYEE")))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete(documentPath(companyId) + "/" + documentId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNoContent());

        assertFalse(fakeObjectStorage.hasObjectForUploadUrl(uploadUrl));
        mockMvc.perform(get(documentPath(companyId) + "/" + documentId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNotFound());
        assertEquals(0, outboxEventRepository.countByDocumentId(documentId));
    }

    @Test
    void registeredDocumentCannotBeDeletedWhileItsUploadUrlIsValid() throws Exception {
        UUID companyId = UUID.randomUUID();
        String adminToken = createCompanyToken(companyId, "COMPANY_ADMIN");
        JsonNode document = createDocument(companyId, adminToken, "active-upload.pdf");
        UUID documentId = UUID.fromString(document.path("id").asText());

        mockMvc.perform(delete(documentPath(companyId) + "/" + documentId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isConflict());
    }

    @Test
    void failedOutboxPublishIsRecordedForRetry() throws Exception {
        UUID companyId = UUID.randomUUID();
        String token = createCompanyToken(companyId, "EMPLOYEE");
        JsonNode upload = initiateUpload(companyId, token, "retry.pdf");
        UUID documentId = UUID.fromString(upload.path("document").path("id").asText());
        fakeObjectStorage.upload(
                upload.path("uploadUrl").asText(),
                new StoredObjectMetadata(2048, "application/pdf"));

        mockMvc.perform(post(documentPath(companyId) + "/" + documentId + "/complete-upload")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());

        fakeOutboxMessageSender.failNext();
        assertTrue(documentOutboxPublisher.publishNext());

        DocumentOutboxEvent outboxEvent = outboxEventRepository.findAll().stream()
                .filter(event -> event.getDocumentId().equals(documentId))
                .findFirst()
                .orElseThrow();
        assertEquals(1, outboxEvent.getAttemptCount());
        assertEquals("Simulated SQS send failure", outboxEvent.getLastError());
        assertNull(outboxEvent.getPublishedAt());
        assertFalse(documentOutboxPublisher.publishNext());
    }

    @Test
    void mismatchedUploadIsDeletedAndDocumentRemainsRegistered() throws Exception {
        UUID companyId = UUID.randomUUID();
        String token = createCompanyToken(companyId, "EMPLOYEE");
        JsonNode upload = initiateUpload(companyId, token, "invoice.pdf");
        UUID documentId = UUID.fromString(upload.path("document").path("id").asText());
        String uploadUrl = upload.path("uploadUrl").asText();
        fakeObjectStorage.upload(uploadUrl, new StoredObjectMetadata(100, "image/png"));

        mockMvc.perform(post(documentPath(companyId) + "/" + documentId + "/complete-upload")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isUnprocessableEntity());

        assertFalse(fakeObjectStorage.hasObjectForUploadUrl(uploadUrl));
        mockMvc.perform(get(documentPath(companyId) + "/" + documentId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REGISTERED"));
    }

    @Test
    void companyMemberCannotListOrRetrieveAnotherCompanyDocuments() throws Exception {
        UUID firstCompanyId = UUID.randomUUID();
        UUID secondCompanyId = UUID.randomUUID();
        String firstCompanyToken = createCompanyToken(firstCompanyId, "EMPLOYEE");
        String secondCompanyToken = createCompanyToken(secondCompanyId, "COMPANY_ADMIN");
        JsonNode secondCompanyDocument = createDocument(secondCompanyId, secondCompanyToken, "private.pdf");
        UUID documentId = UUID.fromString(secondCompanyDocument.path("id").asText());

        mockMvc.perform(get(documentPath(secondCompanyId))
                        .header("Authorization", "Bearer " + firstCompanyToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get(documentPath(secondCompanyId) + "/" + documentId)
                        .header("Authorization", "Bearer " + firstCompanyToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void reviewerCanViewButCannotCreateDocumentMetadata() throws Exception {
        UUID companyId = UUID.randomUUID();
        String adminToken = createCompanyToken(companyId, "COMPANY_ADMIN");
        createDocument(companyId, adminToken, "review.pdf");
        String reviewerToken = createCompanyToken(companyId, "REVIEWER");

        mockMvc.perform(get(documentPath(companyId))
                        .header("Authorization", "Bearer " + reviewerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));

        mockMvc.perform(post(documentPath(companyId))
                        .header("Authorization", "Bearer " + reviewerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(documentRequest("reviewer-upload.pdf")))
                .andExpect(status().isForbidden());
    }

    @Test
    void documentMetadataRequiresAuthenticationAndValidSupportedMetadata() throws Exception {
        UUID companyId = UUID.randomUUID();

        mockMvc.perform(get(documentPath(companyId)))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post(documentPath(companyId))
                        .header("Authorization", "Bearer " + createCompanyToken(companyId, "EMPLOYEE"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateDocumentRequest(
                                "unsupported.txt", "text/plain", 10, DocumentType.RECEIPT))))
                .andExpect(status().isBadRequest());
    }

    private String createToken(String issuer, Instant issuedAt, Instant expiresAt) {
        return createToken(issuer, issuedAt, expiresAt, List.of());
    }

    private String createCompanyToken(UUID companyId, String role) {
        return createToken(
                ISSUER,
                Instant.now().minusSeconds(1),
                Instant.now().plusSeconds(60),
                List.of(Map.of("companyId", companyId.toString(), "role", role)));
    }

    private String createToken(
            String issuer,
            Instant issuedAt,
            Instant expiresAt,
            List<Map<String, String>> memberships
    ) {
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .subject("document-service-test-user")
                .issuedAt(issuedAt)
                .expiresAt(expiresAt)
                .claim("memberships", memberships)
                .build();
        JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256).keyId(KEY_ID).build();
        return TEST_IDENTITY.jwtEncoder().encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    private JsonNode createDocument(UUID companyId, String token, String filename) throws Exception {
        return initiateUpload(companyId, token, filename).path("document");
    }

    private JsonNode initiateUpload(UUID companyId, String token, String filename) throws Exception {
        return initiateUpload(companyId, token, filename, DocumentType.INVOICE);
    }

    private JsonNode initiateUpload(
            UUID companyId,
            String token,
            String filename,
            DocumentType documentType
    ) throws Exception {
        MvcResult result = mockMvc.perform(post(documentPath(companyId))
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(documentRequest(filename, documentType)))
                .andExpect(status().isCreated())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private String documentRequest(String filename) throws Exception {
        return documentRequest(filename, DocumentType.INVOICE);
    }

    private String documentRequest(String filename, DocumentType documentType) throws Exception {
        return objectMapper.writeValueAsString(new CreateDocumentRequest(
                filename,
                "application/pdf",
                2048,
                documentType));
    }

    private String documentPath(UUID companyId) {
        return "/api/v1/companies/" + companyId + "/documents";
    }

    private static TestIdentity createTestIdentity() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            KeyPair keyPair = generator.generateKeyPair();
            RSAKey privateJwk = new RSAKey.Builder((RSAPublicKey) keyPair.getPublic())
                    .privateKey((RSAPrivateKey) keyPair.getPrivate())
                    .keyID(KEY_ID)
                    .algorithm(JWSAlgorithm.RS256)
                    .keyUse(KeyUse.SIGNATURE)
                    .build();
            String jwksJson = new JWKSet(privateJwk.toPublicJWK()).toString();
            JwtEncoder jwtEncoder = new NimbusJwtEncoder(
                    new ImmutableJWKSet<>(new JWKSet(privateJwk)));

            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/.well-known/jwks.json", exchange -> {
                byte[] response = jwksJson.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, response.length);
                try (var output = exchange.getResponseBody()) {
                    output.write(response);
                }
            });
            server.start();
            return new TestIdentity(jwtEncoder, server);
        } catch (GeneralSecurityException | IOException exception) {
            throw new ExceptionInInitializerError(exception);
        }
    }

    private record TestIdentity(JwtEncoder jwtEncoder, HttpServer jwksServer) {
    }

    @TestConfiguration
    static class TestStorageConfiguration {

        @Bean
        FakeDocumentObjectStorage fakeDocumentObjectStorage() {
            return new FakeDocumentObjectStorage();
        }

        @Bean
        FakeOutboxMessageSender fakeOutboxMessageSender() {
            return new FakeOutboxMessageSender();
        }
    }

    static class FakeOutboxMessageSender implements OutboxMessageSender {

        private final List<String> messages = new java.util.concurrent.CopyOnWriteArrayList<>();
        private volatile boolean failNext;

        @Override
        public void send(String messageBody) {
            if (failNext) {
                failNext = false;
                throw new IllegalStateException("Simulated SQS send failure");
            }
            messages.add(messageBody);
        }

        void failNext() {
            failNext = true;
        }

        void clear() {
            messages.clear();
            failNext = false;
        }

        List<String> messages() {
            return List.copyOf(messages);
        }
    }

    static class FakeDocumentObjectStorage implements DocumentObjectStorage {

        private final Map<String, String> objectKeysByUrl = new ConcurrentHashMap<>();
        private final Map<String, StoredObjectMetadata> objectsByKey = new ConcurrentHashMap<>();

        @Override
        public PresignedUpload createPresignedUpload(String objectKey, String contentType, long contentLength) {
            String url = "https://s3.test/upload/" + UUID.randomUUID();
            objectKeysByUrl.put(url, objectKey);
            return new PresignedUpload(
                    url,
                    Instant.now().plus(Duration.ofMinutes(10)),
                    Map.of(
                            "content-type", contentType,
                            "content-length", Long.toString(contentLength),
                            "if-none-match", "*"));
        }

        @Override
        public com.clouddoc.document.storage.PresignedDownload createPresignedDownload(String objectKey) {
            return new com.clouddoc.document.storage.PresignedDownload(
                    "https://s3.test/download/" + UUID.randomUUID(),
                    Instant.now().plus(Duration.ofMinutes(10)));
        }

        @Override
        public Optional<StoredObjectMetadata> headObject(String objectKey) {
            return Optional.ofNullable(objectsByKey.get(objectKey));
        }

        @Override
        public void deleteObject(String objectKey) {
            objectsByKey.remove(objectKey);
        }

        void upload(String uploadUrl, StoredObjectMetadata objectMetadata) {
            String objectKey = objectKeysByUrl.get(uploadUrl);
            if (objectKey == null) {
                throw new IllegalArgumentException("Unknown test upload URL");
            }
            objectsByKey.put(objectKey, objectMetadata);
        }

        boolean hasObjectForUploadUrl(String uploadUrl) {
            String objectKey = objectKeysByUrl.get(uploadUrl);
            return objectKey != null && objectsByKey.containsKey(objectKey);
        }
    }
}
