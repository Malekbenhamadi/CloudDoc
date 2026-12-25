package com.clouddoc.processing.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.EnableScheduling;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.sqs.SqsClient;

@Configuration
@EnableScheduling
@Profile("!test")
public class SqsConsumerConfiguration {

    @Bean(destroyMethod = "close")
    SqsClient sqsClient(Region awsRegion) {
        return SqsClient.builder()
                .region(awsRegion)
                .build();
    }

    @Bean
    Region awsRegion(@Value("${aws.region}") String region) {
        return Region.of(region);
    }
}
