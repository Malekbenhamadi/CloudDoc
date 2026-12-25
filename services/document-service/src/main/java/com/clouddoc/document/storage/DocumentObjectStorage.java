package com.clouddoc.document.storage;

import java.time.Duration;
import java.util.Optional;

public interface DocumentObjectStorage {

    Duration UPLOAD_URL_LIFETIME = Duration.ofMinutes(10);

    PresignedUpload createPresignedUpload(String objectKey, String contentType, long contentLength);

    PresignedDownload createPresignedDownload(String objectKey);

    Optional<StoredObjectMetadata> headObject(String objectKey);

    void deleteObject(String objectKey);
}
