package com.worksphere.backend.task;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface IdempotencyKeyRepository extends JpaRepository<IdempotencyKey, Long> {

    /**
     * Atomically claims a key. Returns 1 if this request claimed it, 0 if another request already
     * did. Under concurrency the second INSERT blocks on the unique index until the first
     * transaction commits or rolls back, so exactly one request ever "wins".
     */
    @Modifying
    @Query(value = """
            insert into idempotency_keys (user_id, idem_key, resource_type, created_at)
            values (:userId, :key, :type, now())
            on conflict (user_id, idem_key) do nothing
            """, nativeQuery = true)
    int claim(@Param("userId") Long userId, @Param("key") String key, @Param("type") String type);

    @Modifying
    @Query("update IdempotencyKey k set k.resourceId = :resourceId where k.userId = :userId and k.idemKey = :key")
    int attachResource(@Param("userId") Long userId, @Param("key") String key,
                       @Param("resourceId") Long resourceId);

    @Query("select k from IdempotencyKey k where k.userId = :userId and k.idemKey = :key")
    Optional<IdempotencyKey> find(@Param("userId") Long userId, @Param("key") String key);
}
