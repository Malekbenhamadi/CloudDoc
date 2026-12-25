package com.clouddoc.processing.handlers;

import com.clouddoc.contracts.events.DocumentUploadedEvent;
import com.clouddoc.processing.services.ProcessingJobService;
import org.springframework.stereotype.Component;

@Component
public class DocumentUploadedEventHandler {

    private final ProcessingJobService processingJobService;

    public DocumentUploadedEventHandler(ProcessingJobService processingJobService) {
        this.processingJobService = processingJobService;
    }

    public void handle(DocumentUploadedEvent event) {
        processingJobService.enqueue(event);
    }
}
