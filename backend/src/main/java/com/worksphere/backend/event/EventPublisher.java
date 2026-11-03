package com.worksphere.backend.event;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Transactional outbox writer. The event row is inserted in the SAME transaction as the business
 * change, so we can never emit an event for a change that rolled back, or lose one that committed.
 */
@Service
public class EventPublisher {

    public static final String TASK_ASSIGNED = "TASK_ASSIGNED";
    public static final String COMMENT_ADDED = "COMMENT_ADDED";
    public static final String MEMBER_ADDED = "MEMBER_ADDED";

    private final DomainEventRepository repository;

    public EventPublisher(DomainEventRepository repository) {
        this.repository = repository;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void publish(String type, Long organizationId, Long actorId, Long targetUserId,
                        Long aggregateId, String message) {
        String safe = message.substring(0, Math.min(message.length(), 500));
        repository.save(new DomainEvent(type, organizationId, actorId, targetUserId, aggregateId, safe));
    }
}
