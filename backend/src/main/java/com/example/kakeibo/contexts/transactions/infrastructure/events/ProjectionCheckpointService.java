package com.example.kakeibo.contexts.transactions.infrastructure.events;

import com.example.kakeibo.contexts.transactions.infrastructure.persistence.ProjectionCheckpointEntity;
import com.example.kakeibo.contexts.transactions.infrastructure.persistence.ProjectionCheckpointRepository;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

@Service
public class ProjectionCheckpointService {

    private final ProjectionCheckpointRepository projectionCheckpointRepository;

    public ProjectionCheckpointService(ProjectionCheckpointRepository projectionCheckpointRepository) {
        this.projectionCheckpointRepository = projectionCheckpointRepository;
    }

    public boolean markIfNotProcessed(UUID eventId, String consumerName) {
        if (projectionCheckpointRepository.existsByEventIdAndConsumerName(eventId, consumerName)) {
            return false;
        }
        ProjectionCheckpointEntity checkpoint = new ProjectionCheckpointEntity();
        checkpoint.setEventId(eventId);
        checkpoint.setConsumerName(consumerName);
        checkpoint.setProcessedAt(OffsetDateTime.now());
        try {
            projectionCheckpointRepository.save(checkpoint);
            return true;
        } catch (DataIntegrityViolationException ex) {
            return false;
        }
    }
}
