package com.clouddoc.processing.messaging;

import com.clouddoc.processing.dto.TextractCompletionNotification;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

@Component
public class TextractCompletionNotificationParser {

    private final ObjectMapper objectMapper;

    public TextractCompletionNotificationParser(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public TextractCompletionNotification parse(String body) {
        try {
            JsonNode envelope = objectMapper.readTree(body);
            JsonNode notification = envelope.hasNonNull("Message")
                    ? objectMapper.readTree(envelope.path("Message").asText())
                    : envelope;
            String jobId = notification.path("JobId").asText(null);
            String status = notification.path("Status").asText(null);
            String api = notification.path("API").asText(null);
            String statusMessage = notification.path("StatusMessage").asText(null);
            if (jobId == null || status == null || api == null) {
                throw new IllegalArgumentException("Textract completion message is missing required fields");
            }
            return new TextractCompletionNotification(jobId, status, api, statusMessage);
        } catch (JsonProcessingException exception) {
            throw new IllegalArgumentException("Textract completion message is not valid JSON", exception);
        }
    }
}
