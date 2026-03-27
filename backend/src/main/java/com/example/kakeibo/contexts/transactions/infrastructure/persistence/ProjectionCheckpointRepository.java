package com.example.kakeibo.contexts.transactions.infrastructure.persistence;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProjectionCheckpointRepository extends JpaRepository<ProjectionCheckpointEntity, UUID> {

    boolean existsByEventIdAndConsumerName(UUID eventId, String consumerName);
}
