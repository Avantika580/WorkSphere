package com.worksphere.backend.activity;

import com.worksphere.backend.realtime.OrgChangedEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ActivityService {

    public static final String PROJECT = "PROJECT";
    public static final String TASK = "TASK";
    public static final String ORGANIZATION = "ORGANIZATION";

    private final ActivityLogRepository repository;
    private final ApplicationEventPublisher publisher;

    public ActivityService(ActivityLogRepository repository, ApplicationEventPublisher publisher) {
        this.repository = repository;
        this.publisher = publisher;
    }

    /** Joins the caller's transaction: the audit row commits or rolls back with the change itself. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(Long organizationId, Long actorId, String entityType, Long entityId,
                       String action, String details) {
        String safe = details == null ? null : details.substring(0, Math.min(details.length(), 500));
        repository.save(new ActivityLog(organizationId, actorId, entityType, entityId, action, safe));
        // Every audited change doubles as a live-update signal; delivered only after the transaction commits.
        publisher.publishEvent(new OrgChangedEvent(organizationId, entityType, entityId, action, actorId));
    }

    @Transactional(readOnly = true)
    public Page<ActivityLog> forOrganization(Long organizationId, Pageable pageable) {
        return repository.findByOrganizationId(organizationId, pageable);
    }

    @Transactional(readOnly = true)
    public Page<ActivityLog> forEntity(Long organizationId, String entityType, Long entityId, Pageable pageable) {
        return repository.findByOrganizationIdAndEntityTypeAndEntityId(
                organizationId, entityType, entityId, pageable);
    }
}
