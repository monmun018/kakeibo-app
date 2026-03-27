package com.example.kakeibo.contexts.transactions.infrastructure.persistence;

import java.util.List;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OutboxEventRepository extends JpaRepository<OutboxEventEntity, UUID> {

    @Query(value = """
            select * from outbox_events
            where (status = 'PENDING' or status = 'FAILED')
              and retry_count < :maxRetries
            order by created_at asc
            limit :limit
            """, nativeQuery = true)
    List<OutboxEventEntity> findPublishable(@Param("maxRetries") int maxRetries, @Param("limit") int limit);

    @Query("""
            select count(e) from OutboxEventEntity e
            where (e.status = 'PENDING' or e.status = 'FAILED')
              and e.retryCount < :maxRetries
            """)
    long countPublishable(@Param("maxRetries") int maxRetries);

    @Query(value = """
            select min(created_at) from outbox_events
            where (status = 'PENDING' or status = 'FAILED')
              and retry_count < :maxRetries
            """, nativeQuery = true)
    Optional<OffsetDateTime> findOldestPublishableCreatedAt(@Param("maxRetries") int maxRetries);
}
