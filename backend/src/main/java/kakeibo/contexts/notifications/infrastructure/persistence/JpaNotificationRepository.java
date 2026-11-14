package kakeibo.contexts.notifications.infrastructure.persistence;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import kakeibo.contexts.notifications.application.NotificationFilter;
import kakeibo.contexts.notifications.application.NotificationMutationStatus;
import kakeibo.contexts.notifications.application.NotificationPage;
import kakeibo.contexts.notifications.application.NotificationProjection;
import kakeibo.contexts.notifications.application.NotificationRepository;
import kakeibo.contexts.notifications.application.NotificationView;
import kakeibo.contexts.notifications.domain.NotificationActionType;
import kakeibo.contexts.notifications.domain.NotificationCategory;
import kakeibo.contexts.notifications.domain.NotificationPriority;
import kakeibo.contexts.notifications.domain.NotificationType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/** JPA-backed adapter implementing the NotificationRepository port. */
@Repository
public class JpaNotificationRepository implements NotificationRepository {

    private final NotificationJpaRepository jpaRepository;
    private final ObjectMapper objectMapper;

    /**
     * Constructs the repository adapter with JPA repository and JSON mapper.
     *
     * @param jpaRepository Spring Data JPA repository
     * @param objectMapper Jackson object mapper for parameter serialization
     */
    public JpaNotificationRepository(
            NotificationJpaRepository jpaRepository, ObjectMapper objectMapper) {
        this.jpaRepository = jpaRepository;
        this.objectMapper = objectMapper;
    }

    @Override
    @Transactional
    public boolean insertIfAbsent(NotificationProjection projection, UUID notificationId) {
        String contentParamsJson = toJson(projection.contentParams());
        String actionParamsJson = toJson(projection.actionParams());

        int affected =
                jpaRepository.insertIfAbsent(
                        notificationId,
                        projection.userId(),
                        projection.sourceEventId(),
                        projection.type().name(),
                        projection.category().name(),
                        projection.priority().name(),
                        contentParamsJson,
                        projection.actionType() != null ? projection.actionType().name() : null,
                        actionParamsJson,
                        projection.deduplicationKey(),
                        projection.createdAt());

        return affected > 0;
    }

    @Override
    @Transactional(readOnly = true)
    public NotificationPage list(UUID userId, NotificationFilter filter, int page, int size) {
        Page<NotificationEntity> pageResult =
                jpaRepository.findFiltered(userId, filter.name(), PageRequest.of(page, size));
        List<NotificationView> views = pageResult.getContent().stream().map(this::toView).toList();
        return new NotificationPage(views, page, size, pageResult.getTotalElements());
    }

    @Override
    @Transactional(readOnly = true)
    public long countUnread(UUID userId) {
        return jpaRepository.countByUserIdAndReadAtIsNullAndDismissedAtIsNull(userId);
    }

    @Override
    @Transactional
    public NotificationMutationStatus markReadWithStatus(
            UUID userId, UUID notificationId, OffsetDateTime now) {
        if (jpaRepository.markReadIfUnread(userId, notificationId, now) > 0) {
            return NotificationMutationStatus.CHANGED;
        }
        return jpaRepository.existsByIdAndUserIdAndDismissedAtIsNull(notificationId, userId)
                ? NotificationMutationStatus.UNCHANGED
                : NotificationMutationStatus.NOT_FOUND;
    }

    @Override
    @Transactional
    public boolean markRead(UUID userId, UUID notificationId, OffsetDateTime now) {
        return markReadWithStatus(userId, notificationId, now) != NotificationMutationStatus.NOT_FOUND;
    }

    @Override
    @Transactional
    public int markAllRead(UUID userId, OffsetDateTime now) {
        return jpaRepository.markAllRead(userId, now);
    }

    @Override
    @Transactional
    public NotificationMutationStatus dismissWithStatus(
            UUID userId, UUID notificationId, OffsetDateTime now) {
        if (jpaRepository.dismissIfActive(userId, notificationId, now) > 0) {
            return NotificationMutationStatus.CHANGED;
        }
        return jpaRepository.existsByIdAndUserId(notificationId, userId)
                ? NotificationMutationStatus.UNCHANGED
                : NotificationMutationStatus.NOT_FOUND;
    }

    @Override
    @Transactional
    public boolean dismiss(UUID userId, UUID notificationId, OffsetDateTime now) {
        return dismissWithStatus(userId, notificationId, now) != NotificationMutationStatus.NOT_FOUND;
    }

    @Override
    @Transactional
    public int dismissAll(UUID userId, OffsetDateTime now) {
        return jpaRepository.dismissAll(userId, now);
    }

    @Override
    @Transactional
    public int deleteCreatedBefore(OffsetDateTime cutoff, int limit) {
        return jpaRepository.deleteCreatedBefore(cutoff, limit);
    }

    /**
     * Serializes notification parameter maps to JSON string.
     *
     * @throws IllegalStateException when parameter serialization fails
     */
    private String toJson(Map<String, Object> params) {
        if (params == null || params.isEmpty()) {
            return "{}";
        }
        try {
            return objectMapper.writeValueAsString(params);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to serialize notification parameters to JSON", ex);
        }
    }

    private NotificationView toView(NotificationEntity entity) {
        return new NotificationView(
                entity.getId(),
                NotificationType.valueOf(entity.getNotificationType()),
                NotificationCategory.valueOf(entity.getCategory()),
                NotificationPriority.valueOf(entity.getPriority()),
                entity.getContentParams() != null ? entity.getContentParams() : Map.of(),
                entity.getActionType() != null
                        ? NotificationActionType.valueOf(entity.getActionType())
                        : null,
                entity.getActionParams() != null ? entity.getActionParams() : Map.of(),
                entity.getCreatedAt(),
                entity.getReadAt());
    }
}
