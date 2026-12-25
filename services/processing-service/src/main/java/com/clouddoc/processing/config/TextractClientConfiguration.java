package com.clouddoc.processing.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.textract.TextractClient;

@Configuration
@Profile("!test")
public class TextractClientConfiguration {

    @Bean(destroyMethod = "close")
    TextractClient textractClient(Region awsRegion) {
        return TextractClient.builder()
                .region(awsRegion)
                .build();
    }
}
