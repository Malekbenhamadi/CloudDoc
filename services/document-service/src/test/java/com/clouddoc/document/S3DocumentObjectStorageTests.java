package com.clouddoc.document;

import com.clouddoc.document.storage.PresignedUpload;
import com.clouddoc.document.storage.S3DocumentObjectStorage;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

import java.net.URI;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class S3DocumentObjectStorageTests {

    @Test
    void presignedPutRequiresExpectedMetadataAndPreventsOverwriting() {
        StaticCredentialsProvider credentials = StaticCredentialsProvider.create(
                AwsBasicCredentials.create("test-access-key", "test-secret-key"));
        try (S3Presigner presigner = S3Presigner.builder()
                .region(Region.US_EAST_1)
                .credentialsProvider(credentials)
                .endpointOverride(URI.create("https://s3.us-east-1.amazonaws.com"))
                .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(true).build())
                .build()) {
            S3DocumentObjectStorage storage = new S3DocumentObjectStorage(
                    mock(S3Client.class),
                    presigner,
                    "clouddoc-test");

            PresignedUpload upload = storage.createPresignedUpload(
                    "companies/" + UUID.randomUUID() + "/documents/" + UUID.randomUUID() + "/original",
                    "application/pdf",
                    2048);
            Map<String, String> requiredHeaders = upload.requiredHeaders().entrySet().stream()
                    .collect(Collectors.toMap(
                            entry -> entry.getKey().toLowerCase(Locale.ROOT),
                            Map.Entry::getValue));

            assertTrue(upload.url().contains("X-Amz-Signature="));
            assertEquals("application/pdf", requiredHeaders.get("content-type"));
            assertEquals("2048", requiredHeaders.get("content-length"));
            assertEquals("*", requiredHeaders.get("if-none-match"));
        }
    }
}
