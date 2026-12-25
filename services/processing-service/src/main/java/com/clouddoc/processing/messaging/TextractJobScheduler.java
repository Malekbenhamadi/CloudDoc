package com.clouddoc.processing.messaging;

import com.clouddoc.processing.services.TextractJobDispatcher;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@Profile("!test")
public class TextractJobScheduler {

    private final TextractJobDispatcher textractJobDispatcher;

    public TextractJobScheduler(TextractJobDispatcher textractJobDispatcher) {
        this.textractJobDispatcher = textractJobDispatcher;
    }

    @Scheduled(fixedDelayString = "${messaging.textract.dispatch-delay-ms:1000}")
    public void dispatchQueuedJob() {
        textractJobDispatcher.startNextQueuedJob();
    }
}
