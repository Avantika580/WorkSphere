package com.worksphere.backend.activity;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ActivityLogRepository extends JpaRepository<ActivityLog, Long> {

    Page<ActivityLog> findByOrganizationId(Long organizationId, Pageable pageable);

    Page<ActivityLog> findByOrganizationIdAndEntityTypeAndEntityId(
            Long organizationId, String entityType, Long entityId, Pageable pageable);
}
