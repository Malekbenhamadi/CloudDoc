package com.clouddoc.document.config;

import com.clouddoc.document.storage.DocumentObjectStorage;
import com.clouddoc.document.storage.S3DocumentObjectStorage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

@Configuration
@Profile("!test")
public class S3ObjectStorageConfiguration {

    @Bean
    Region awsRegion(@Value("${aws.region}") String region) {
        return Region.of(region);
    }

    @Bean(destroyMethod = "close")
    S3Client s3Client(Region awsRegion) {
        return S3Client.builder()
                .region(awsRegion)
                .build();
    }

    @Bean(destroyMethod = "close")
    S3Presigner s3Presigner(Region awsRegion) {
        return S3Presigner.builder()
                .region(awsRegion)
                .build();
    }

    @Bean
    DocumentObjectStorage documentObjectStorage(
            S3Client s3Client,
            S3Presigner s3Presigner,
            @Value("${aws.s3.bucket}") String bucket
    ) {
        return new S3DocumentObjectStorage(s3Client, s3Presigner, bucket);
    }
}
