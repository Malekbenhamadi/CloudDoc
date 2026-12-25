package com.clouddoc.document.storage;

import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteMarkerEntry;
import software.amazon.awssdk.services.s3.model.DeleteObjectsRequest;
import software.amazon.awssdk.services.s3.model.ListObjectVersionsRequest;
import software.amazon.awssdk.services.s3.model.ListObjectVersionsResponse;
import software.amazon.awssdk.services.s3.model.ObjectIdentifier;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public class S3DocumentObjectStorage implements DocumentObjectStorage {

    private static final Duration DOWNLOAD_URL_LIFETIME = Duration.ofMinutes(10);

    private final S3Client s3Client;
    private final S3Presigner s3Presigner;
    private final String bucket;

    public S3DocumentObjectStorage(S3Client s3Client, S3Presigner s3Presigner, String bucket) {
        this.s3Client = s3Client;
        this.s3Presigner = s3Presigner;
        this.bucket = bucket;
    }

    @Override
    public PresignedUpload createPresignedUpload(String objectKey, String contentType, long contentLength) {
        PutObjectRequest putObjectRequest = PutObjectRequest.builder()
                .bucket(bucket)
                .key(objectKey)
                .contentType(contentType)
                .contentLength(contentLength)
                .ifNoneMatch("*")
                .build();
        PutObjectPresignRequest presignRequest = PutObjectPresignRequest.builder()
                .signatureDuration(UPLOAD_URL_LIFETIME)
                .putObjectRequest(putObjectRequest)
                .build();

        var presignedRequest = s3Presigner.presignPutObject(presignRequest);
        Map<String, String> requiredHeaders = new LinkedHashMap<>();
        presignedRequest.signedHeaders().forEach((name, values) -> {
            if (!"host".equalsIgnoreCase(name)) {
                requiredHeaders.put(name, String.join(",", values));
            }
        });

        return new PresignedUpload(
                presignedRequest.url().toExternalForm(),
                presignedRequest.expiration(),
                Map.copyOf(requiredHeaders));
    }

    @Override
    public PresignedDownload createPresignedDownload(String objectKey) {
        var presignedRequest = s3Presigner.presignGetObject(GetObjectPresignRequest.builder()
                .signatureDuration(DOWNLOAD_URL_LIFETIME)
                .getObjectRequest(GetObjectRequest.builder()
                        .bucket(bucket)
                        .key(objectKey)
                        .build())
                .build());
        return new PresignedDownload(
                presignedRequest.url().toExternalForm(),
                presignedRequest.expiration());
    }

    @Override
    public Optional<StoredObjectMetadata> headObject(String objectKey) {
        try {
            HeadObjectResponse response = s3Client.headObject(HeadObjectRequest.builder()
                    .bucket(bucket)
                    .key(objectKey)
                    .build());
            return Optional.of(new StoredObjectMetadata(response.contentLength(), response.contentType()));
        } catch (S3Exception exception) {
            if (exception.statusCode() == 404) {
                return Optional.empty();
            }
            throw exception;
        }
    }

    @Override
    public void deleteObject(String objectKey) {
        String keyMarker = null;
        String versionIdMarker = null;
        do {
            ListObjectVersionsRequest.Builder request = ListObjectVersionsRequest.builder()
                    .bucket(bucket)
                    .prefix(objectKey);
            if (keyMarker != null) {
                request.keyMarker(keyMarker);
            }
            if (versionIdMarker != null) {
                request.versionIdMarker(versionIdMarker);
            }
            ListObjectVersionsResponse response = s3Client.listObjectVersions(request.build());
            List<ObjectIdentifier> versions = new ArrayList<>();
            response.versions().stream()
                    .filter(version -> objectKey.equals(version.key()))
                    .forEach(version -> versions.add(ObjectIdentifier.builder()
                            .key(objectKey)
                            .versionId(version.versionId())
                            .build()));
            response.deleteMarkers().stream()
                    .filter(marker -> objectKey.equals(marker.key()))
                    .forEach(marker -> versions.add(ObjectIdentifier.builder()
                            .key(objectKey)
                            .versionId(marker.versionId())
                            .build()));
            if (!versions.isEmpty()) {
                var deletion = s3Client.deleteObjects(DeleteObjectsRequest.builder()
                        .bucket(bucket)
                        .delete(software.amazon.awssdk.services.s3.model.Delete.builder()
                                .objects(versions)
                                .quiet(true)
                                .build())
                        .build());
                if (!deletion.errors().isEmpty()) {
                    throw new IllegalStateException("Could not permanently delete the document from S3");
                }
            }
            keyMarker = response.nextKeyMarker();
            versionIdMarker = response.nextVersionIdMarker();
            if (!response.isTruncated()) {
                break;
            }
        } while (true);
    }
}
