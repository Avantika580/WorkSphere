package com.worksphere.backend.event;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface DomainEventRepository extends JpaRepository<DomainEvent, Long> {

    /**
     * Claims a batch of pending events. SKIP LOCKED lets several app instances poll the same
     * table concurrently without blocking each other or processing an event twice.
     */
    @Query(value = """
            select * from domain_events
            where status = 'PENDING'
            order by id
            limit :limit
            for update skip locked
            """, nativeQuery = true)
    List<DomainEvent> lockPendingBatch(@Param("limit") int limit);

    long countByStatus(EventStatus status);
}
