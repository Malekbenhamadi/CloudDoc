package com.clouddoc.enrichment.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import software.amazon.awssdk.core.client.config.ClientOverrideConfiguration;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.bedrockruntime.BedrockRuntimeClient;
import software.amazon.awssdk.services.sqs.SqsClient;

import java.time.Duration;

@Configuration
@Profile("!test")
public class AwsClientConfiguration {

    @Bean
    Region awsRegion(@Value("${aws.region}") String region) {
        return Region.of(region);
    }

    @Bean(destroyMethod = "close")
    BedrockRuntimeClient bedrockRuntimeClient(Region awsRegion) {
        return BedrockRuntimeClient.builder()
                .region(awsRegion)
                .overrideConfiguration(ClientOverrideConfiguration.builder()
                        .apiCallTimeout(Duration.ofSeconds(90))
                        .apiCallAttemptTimeout(Duration.ofSeconds(30))
                        .build())
                .build();
    }

    @Bean(destroyMethod = "close")
    SqsClient sqsClient(Region awsRegion) {
        return SqsClient.builder()
                .region(awsRegion)
                .build();
    }
}
