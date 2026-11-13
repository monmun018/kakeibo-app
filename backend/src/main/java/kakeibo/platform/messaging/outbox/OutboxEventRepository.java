package kakeibo.platform.messaging.outbox;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Persistence contract for querying and updating transactional outbox event rows. */
public interface OutboxEventRepository extends JpaRepository<OutboxEventEntity, UUID> {

    /**
     * Finds up to {@code limit} {@code PENDING} or {@code FAILED} events below {@code maxRetries}
     * ordered oldest-first by {@code created_at}.
     */
    @Query(
            value =
                    """
            select * from outbox_events
            where (status = 'PENDING' or status = 'FAILED')
              and retry_count < :maxRetries
            order by created_at asc
            limit :limit
            """,
            nativeQuery = true)
    List<OutboxEventEntity> findPublishable(
            @Param("maxRetries") int maxRetries, @Param("limit") int limit);

    /**
     * Finds up to {@code limit} {@code PENDING} or {@code FAILED} events matching {@code prefix}
     * below {@code maxRetries}, ordered oldest-first by {@code created_at}.
     */
    @Query(
            value =
                    """
            select * from outbox_events
            where (status = 'PENDING' or status = 'FAILED')
              and retry_count < :maxRetries
              and routing_key like concat(:prefix, '%')
            order by created_at asc
            limit :limit
            """,
            nativeQuery = true)
    List<OutboxEventEntity> findPublishableByRoutingKeyPrefix(
            @Param("prefix") String prefix,
            @Param("maxRetries") int maxRetries,
            @Param("limit") int limit);

    /** Counts {@code PENDING} or {@code FAILED} events below {@code maxRetries}. */
    @Query(
            """
            select count(e) from OutboxEventEntity e
            where (e.status = 'PENDING' or e.status = 'FAILED')
              and e.retryCount < :maxRetries
            """)
    long countPublishable(@Param("maxRetries") int maxRetries);

    /** Counts {@code PENDING} or {@code FAILED} events matching {@code prefix} below {@code maxRetries}. */
    @Query(
            """
            select count(e) from OutboxEventEntity e
            where (e.status = 'PENDING' or e.status = 'FAILED')
              and e.retryCount < :maxRetries
              and e.routingKey like concat(:prefix, '%')
            """)
    long countPublishableByRoutingKeyPrefix(
            @Param("prefix") String prefix, @Param("maxRetries") int maxRetries);

    /**
     * Returns the earliest {@code created_at} timestamp among {@code PENDING} or {@code FAILED}
     * events below {@code maxRetries}.
     */
    @Query(
            value =
                    """
            select min(created_at) from outbox_events
            where (status = 'PENDING' or status = 'FAILED')
              and retry_count < :maxRetries
            """,
            nativeQuery = true)
    Optional<OffsetDateTime> findOldestPublishableCreatedAt(@Param("maxRetries") int maxRetries);

    /**
     * Returns the earliest {@code created_at} timestamp among {@code PENDING} or {@code FAILED}
     * events matching {@code prefix} below {@code maxRetries}.
     */
    @Query(
            value =
                    """
            select min(created_at) from outbox_events
            where (status = 'PENDING' or status = 'FAILED')
              and retry_count < :maxRetries
              and routing_key like concat(:prefix, '%')
            """,
            nativeQuery = true)
    Optional<OffsetDateTime> findOldestPublishableCreatedAtByRoutingKeyPrefix(
            @Param("prefix") String prefix, @Param("maxRetries") int maxRetries);
}
