package com.worksphere.backend.notification;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface NotificationRepository extends JpaRepository<Notification, Long> {

    // Only notifications from organizations the user still belongs to are visible.
    @Query("""
            select n from Notification n
            where n.userId = :userId
              and n.organizationId in (select m.organizationId from Membership m where m.userId = :userId)
            """)
    Page<Notification> findVisible(@Param("userId") Long userId, Pageable pageable);

    @Query("""
            select count(n) from Notification n
            where n.userId = :userId and n.read = false
              and n.organizationId in (select m.organizationId from Membership m where m.userId = :userId)
            """)
    long countUnread(@Param("userId") Long userId);

    Optional<Notification> findByIdAndUserId(Long id, Long userId);

    @Modifying
    @Query("update Notification n set n.read = true where n.userId = :userId and n.read = false")
    int markAllRead(@Param("userId") Long userId);
}
