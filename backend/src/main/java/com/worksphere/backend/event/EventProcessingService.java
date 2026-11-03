package com.worksphere.backend.event;

import com.worksphere.backend.notification.Notification;
import com.worksphere.backend.notification.NotificationRepository;
import com.worksphere.backend.organization.MembershipRepository;
import com.worksphere.backend.realtime.UserNotifiedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** Turns pending outbox events into notifications. Safe to run on many instances at once. */
@Service
public class EventProcessingService {

    static final int BATCH_SIZE = 50;
    static final int MAX_ATTEMPTS = 5;
    private static final Logger log = LoggerFactory.getLogger(EventProcessingService.class);

    private final DomainEventRepository events;
    private final NotificationRepository notifications;
    private final MembershipRepository memberships;
    private final ApplicationEventPublisher publisher;

    public EventProcessingService(DomainEventRepository events, NotificationRepository notifications,
                                  MembershipRepository memberships, ApplicationEventPublisher publisher) {
        this.events = events;
        this.notifications = notifications;
        this.memberships = memberships;
        this.publisher = publisher;
    }

    /** @return number of events picked up in this batch */
    @Transactional
    public int processBatch() {
        List<DomainEvent> batch = events.lockPendingBatch(BATCH_SIZE);
        for (DomainEvent event : batch) {
            try {
                handle(event);
                event.markProcessed();
            } catch (RuntimeException ex) {
                log.warn("Event {} failed (attempt {}): {}", event.getId(), event.getAttempts() + 1, ex.getMessage());
                event.recordFailure(ex.getMessage(), MAX_ATTEMPTS);
            }
        }
        return batch.size();
    }

    private void handle(DomainEvent event) {
        Long target = event.getTargetUserId();
        if (target == null || target.equals(event.getActorId())) {
            return; // nobody to notify, or the actor caused it themselves
        }
        // The recipient may have left the organization since the event was recorded.
        if (!memberships.existsByOrganizationIdAndUserId(event.getOrganizationId(), target)) {
            return;
        }
        notifications.save(new Notification(target, event.getOrganizationId(), event.getMessage()));
        publisher.publishEvent(new UserNotifiedEvent(target)); // pushed to the user's sockets after commit
    }
}
