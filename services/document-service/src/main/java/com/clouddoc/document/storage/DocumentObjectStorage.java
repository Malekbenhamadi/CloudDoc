package com.clouddoc.document.storage;

import java.util.Optional;

public interface DocumentObjectStorage {

    PresignedUpload createPresignedUpload(String objectKey, String contentType, long contentLength);

    Optional<StoredObjectMetadata> headObject(String objectKey);

    void deleteObject(String objectKey);
}
