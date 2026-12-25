package com.clouddoc.processing.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TextractCompletionNotificationParserTests {

    private final TextractCompletionNotificationParser parser =
            new TextractCompletionNotificationParser(new ObjectMapper());

    @Test
    void parsesSnsEnvelopeMessagePayload() {
        var notification = parser.parse("""
                {
                  "Type": "Notification",
                  "Message": "{\\"JobId\\":\\"textract-123\\",\\"Status\\":\\"SUCCEEDED\\",\\"API\\":\\"StartExpenseAnalysis\\"}"
                }
                """);

        assertEquals("textract-123", notification.jobId());
        assertEquals("SUCCEEDED", notification.status());
        assertEquals("StartExpenseAnalysis", notification.api());
    }

    @Test
    void rejectsMalformedOrIncompleteNotifications() {
        assertThrows(IllegalArgumentException.class, () -> parser.parse("not-json"));
        assertThrows(IllegalArgumentException.class, () -> parser.parse("{\"JobId\":\"textract-123\"}"));
    }
}
