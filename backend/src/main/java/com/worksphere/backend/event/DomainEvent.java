package com.worksphere.backend.event;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "domain_events")
public class DomainEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "event_type", nullable = false, length = 50, updatable = false)
    private String eventType;

    @Column(name = "organization_id", nullable = false, updatable = false)
    private Long organizationId;

    @Column(name = "actor_id", nullable = false, updatable = false)
    private Long actorId;

    @Column(name = "target_user_id", updatable = false)
    private Long targetUserId;

    @Column(name = "aggregate_id", nullable = false, updatable = false)
    private Long aggregateId;

    @Column(nullable = false, length = 500, updatable = false)
    private String message;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private EventStatus status;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "last_error", length = 500)
    private String lastError;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "processed_at")
    private Instant processedAt;

    protected DomainEvent() {
    }

    public DomainEvent(String eventType, Long organizationId, Long actorId, Long targetUserId,
                       Long aggregateId, String message) {
        this.eventType = eventType;
        this.organizationId = organizationId;
        this.actorId = actorId;
        this.targetUserId = targetUserId;
        this.aggregateId = aggregateId;
        this.message = message;
        this.status = EventStatus.PENDING;
    }

    @PrePersist
    void onCreate() {
        this.createdAt = Instant.now();
    }

    public void markProcessed() {
        this.status = EventStatus.PROCESSED;
        this.processedAt = Instant.now();
        this.lastError = null;
    }

    /** Retries until maxAttempts, then parks the event as FAILED for manual inspection. */
    public void recordFailure(String error, int maxAttempts) {
        this.attempts++;
        this.lastError = error == null ? "unknown error"
                : error.substring(0, Math.min(error.length(), 500));
        if (this.attempts >= maxAttempts) {
            this.status = EventStatus.FAILED;
            this.processedAt = Instant.now();
        }
    }

    public Long getId() { return id; }
    public String getEventType() { return eventType; }
    public Long getOrganizationId() { return organizationId; }
    public Long getActorId() { return actorId; }
    public Long getTargetUserId() { return targetUserId; }
    public Long getAggregateId() { return aggregateId; }
    public String getMessage() { return message; }
    public EventStatus getStatus() { return status; }
    public int getAttempts() { return attempts; }
    public String getLastError() { return lastError; }
}
