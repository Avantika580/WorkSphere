package com.worksphere.backend.event;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "worksphere.events.scheduling-enabled", havingValue = "true", matchIfMissing = true)
public class EventScheduler {

    private static final Logger log = LoggerFactory.getLogger(EventScheduler.class);

    private final EventProcessingService processing;

    public EventScheduler(EventProcessingService processing) {
        this.processing = processing;
    }

    @Scheduled(fixedDelayString = "${worksphere.events.poll-interval-ms:2000}")
    public void poll() {
        try {
            int n = processing.processBatch();
            if (n > 0) {
                log.debug("Processed {} outbox events", n);
            }
        } catch (RuntimeException ex) {
            log.error("Outbox polling failed; will retry on next tick", ex);
        }
    }
}
