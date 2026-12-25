package com.clouddoc.document;

import com.clouddoc.document.storage.PresignedUpload;
import com.clouddoc.document.storage.S3DocumentObjectStorage;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.DeleteMarkerEntry;
import software.amazon.awssdk.services.s3.model.DeleteObjectsRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectsResponse;
import software.amazon.awssdk.services.s3.model.ListObjectVersionsRequest;
import software.amazon.awssdk.services.s3.model.ListObjectVersionsResponse;
import software.amazon.awssdk.services.s3.model.ObjectVersion;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

import java.net.URI;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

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
            assertTrue(storage.createPresignedDownload("documents/original")
                    .url().contains("X-Amz-Signature="));
        }
    }

    @Test
    void permanentDeleteRemovesObjectVersionsAndDeleteMarkers() {
        S3Client s3Client = mock(S3Client.class);
        String objectKey = "companies/company/documents/document/original";
        when(s3Client.listObjectVersions(any(ListObjectVersionsRequest.class)))
                .thenReturn(ListObjectVersionsResponse.builder()
                        .versions(ObjectVersion.builder().key(objectKey).versionId("version-1").build())
                        .deleteMarkers(DeleteMarkerEntry.builder().key(objectKey).versionId("marker-1").build())
                        .isTruncated(false)
                        .build());
        when(s3Client.deleteObjects(any(DeleteObjectsRequest.class)))
                .thenReturn(DeleteObjectsResponse.builder().build());
        S3DocumentObjectStorage storage = new S3DocumentObjectStorage(
                s3Client,
                mock(S3Presigner.class),
                "clouddoc-test");

        storage.deleteObject(objectKey);

        var deletionRequest = org.mockito.ArgumentCaptor.forClass(DeleteObjectsRequest.class);
        verify(s3Client).deleteObjects(deletionRequest.capture());
        assertEquals(2, deletionRequest.getValue().delete().objects().size());
        assertTrue(deletionRequest.getValue().delete().objects().stream()
                .allMatch(identifier -> objectKey.equals(identifier.key())));
    }
}
