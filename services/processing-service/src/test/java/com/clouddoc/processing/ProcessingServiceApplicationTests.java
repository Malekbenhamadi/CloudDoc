package com.clouddoc.processing;

import com.clouddoc.contracts.events.DocumentUploadedEvent;
import com.clouddoc.processing.entities.ProcessingJob;
import com.clouddoc.processing.entities.ProcessingJobStatus;
import com.clouddoc.processing.handlers.DocumentUploadedEventHandler;
import com.clouddoc.processing.repositories.ProcessingJobRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest
@ActiveProfiles("test")
class ProcessingServiceApplicationTests {

    @Autowired
    private DocumentUploadedEventHandler eventHandler;

    @Autowired
    private ProcessingJobRepository processingJobRepository;

    @Autowired
    private ObjectMapper objectMapper;

    @BeforeEach
    void clearProcessingJobs() {
        processingJobRepository.deleteAll();
    }

    @Test
    void serializedDuplicateEventsCreateOnlyOneQueuedJobForTheDocument() throws Exception {
        UUID documentId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        DocumentUploadedEvent firstDelivery = event(documentId, companyId, UUID.randomUUID());
        DocumentUploadedEvent redelivery = event(documentId, companyId, firstDelivery.eventId());

        eventHandler.handle(objectMapper.readValue(
                objectMapper.writeValueAsString(firstDelivery),
                DocumentUploadedEvent.class));
        eventHandler.handle(objectMapper.readValue(
                objectMapper.writeValueAsString(redelivery),
                DocumentUploadedEvent.class));
        eventHandler.handle(event(documentId, companyId, UUID.randomUUID()));

        assertEquals(1, processingJobRepository.count());
        ProcessingJob job = processingJobRepository.findAll().get(0);
        assertEquals(documentId, job.getDocumentId());
        assertEquals(companyId, job.getCompanyId());
        assertEquals(ProcessingJobStatus.QUEUED, job.getStatus());
    }

    @Test
    void unsupportedEventTypeIsRejected() {
        DocumentUploadedEvent event = new DocumentUploadedEvent(
                "UNSUPPORTED",
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                "companies/example/original",
                "application/pdf",
                200,
                "INVOICE",
                Instant.now());

        assertThrows(IllegalArgumentException.class, () -> eventHandler.handle(event));
        assertEquals(0, processingJobRepository.count());
    }

    private DocumentUploadedEvent event(UUID documentId, UUID companyId, UUID eventId) {
        return DocumentUploadedEvent.documentUploaded(
                eventId,
                documentId,
                companyId,
                "companies/" + companyId + "/documents/" + documentId + "/original",
                "application/pdf",
                2048,
                "INVOICE",
                Instant.now());
    }
}
