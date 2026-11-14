package kakeibo.contexts.notifications.infrastructure.persistence;

import java.time.OffsetDateTime;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Spring Data JPA repository for notification database operations. */
public interface NotificationJpaRepository extends JpaRepository<NotificationEntity, UUID> {

    /**
     * Inserts a notification row, suppressing duplicates via ON CONFLICT (user_id, deduplication_key)
     * DO NOTHING.
     *
     * @return 1 if row was inserted, 0 if conflict occurred
     */
    @Modifying
    @Query(
            value =
                    """
                    INSERT INTO notifications (
                            id,
                            user_id,
                            source_event_id,
                            notification_type,
                            category,
                            priority,
                            content_params,
                            action_type,
                            action_params,
                            deduplication_key,
                            created_at,
                            read_at,
                            dismissed_at
                    ) VALUES (
                            :id,
                            :userId,
                            :sourceEventId,
                            :notificationType,
                            :category,
                            :priority,
                            CAST(:contentParams AS jsonb),
                            :actionType,
                            CAST(:actionParams AS jsonb),
                            :deduplicationKey,
                            :createdAt,
                            NULL,
                            NULL
                    ) ON CONFLICT (user_id, deduplication_key) DO NOTHING
                    """,
            nativeQuery = true)
    int insertIfAbsent(
            @Param("id") UUID id,
            @Param("userId") UUID userId,
            @Param("sourceEventId") UUID sourceEventId,
            @Param("notificationType") String notificationType,
            @Param("category") String category,
            @Param("priority") String priority,
            @Param("contentParams") String contentParams,
            @Param("actionType") String actionType,
            @Param("actionParams") String actionParams,
            @Param("deduplicationKey") String deduplicationKey,
            @Param("createdAt") OffsetDateTime createdAt);

    /** Counts unread and non-dismissed notifications for the specified user. */
    long countByUserIdAndReadAtIsNullAndDismissedAtIsNull(UUID userId);

    /**
     * Finds visible notifications for a user matching the specified filter criteria.
     *
     * @param userId user identifier
     * @param filter filter name (ALL, UNREAD, ALERTS)
     * @param pageable pagination parameters
     * @return page of matching entities
     */
    @Query(
            value =
                    """
                    SELECT n FROM NotificationEntity n
                    WHERE n.userId = :userId
                        AND n.dismissedAt IS NULL
                        AND (
                            (:filter = 'ALL')
                            OR (:filter = 'UNREAD' AND n.readAt IS NULL)
                            OR (:filter = 'ALERTS' AND (n.priority = 'HIGH' OR n.category = 'BUDGET'))
                        )
                    ORDER BY n.createdAt DESC, n.id DESC
                    """)
    Page<NotificationEntity> findFiltered(
            @Param("userId") UUID userId, @Param("filter") String filter, Pageable pageable);

    /**
     * Sets read_at for a notification if not already set, preserving the first read timestamp.
     *
     * @return number of affected rows (1 if owned and visible, 0 otherwise)
     */
    @Modifying
    @Query(
            value =
                    """
                    UPDATE notifications
                    SET read_at = COALESCE(read_at, :now)
                    WHERE user_id = :userId
                        AND id = :id
                        AND dismissed_at IS NULL
                    """,
            nativeQuery = true)
    int markRead(
            @Param("userId") UUID userId, @Param("id") UUID id, @Param("now") OffsetDateTime now);

    /**
     * Marks a visible notification read only if it is currently unread.
     *
     * @return 1 if transitioned from unread to read, 0 if missing, dismissed, or already read
     */
    @Modifying
    @Query(
            value =
                    """
                    UPDATE notifications
                    SET read_at = :now
                    WHERE user_id = :userId
                        AND id = :id
                        AND dismissed_at IS NULL
                        AND read_at IS NULL
                    """,
            nativeQuery = true)
    int markReadIfUnread(
            @Param("userId") UUID userId, @Param("id") UUID id, @Param("now") OffsetDateTime now);

    /** Checks whether a visible (non-dismissed) notification exists for the user. */
    boolean existsByIdAndUserIdAndDismissedAtIsNull(UUID id, UUID userId);

    /**
     * Marks all unread, visible notifications for a user as read.
     *
     * @return number of rows updated
     */
    @Modifying
    @Query(
            value =
                    """
                    UPDATE notifications
                    SET read_at = :now
                    WHERE user_id = :userId
                        AND read_at IS NULL
                        AND dismissed_at IS NULL
                    """,
            nativeQuery = true)
    int markAllRead(@Param("userId") UUID userId, @Param("now") OffsetDateTime now);

    /**
     * Soft-dismisses a notification for the owning user idempotently, setting dismissed_at if not
     * already set and preserving the original dismissal timestamp on repeated calls.
     *
     * @param userId user identifier
     * @param id notification identifier
     * @param now the dismissal timestamp to record if not previously dismissed
     * @return number of affected rows (1 if owned by the user, 0 if not found or not owned)
     */
    @Modifying
    @Query(
            value =
                    """
                    UPDATE notifications
                    SET dismissed_at = COALESCE(dismissed_at, :now)
                    WHERE user_id = :userId
                        AND id = :id
                    """,
            nativeQuery = true)
    int dismiss(@Param("userId") UUID userId, @Param("id") UUID id, @Param("now") OffsetDateTime now);

    /**
     * Soft-dismisses an active notification only when it has not already been dismissed.
     *
     * @return 1 if transitioned to dismissed, 0 if missing, foreign, or already dismissed
     */
    @Modifying
    @Query(
            value =
                    """
                    UPDATE notifications
                    SET dismissed_at = :now
                    WHERE user_id = :userId
                        AND id = :id
                        AND dismissed_at IS NULL
                    """,
            nativeQuery = true)
    int dismissIfActive(
            @Param("userId") UUID userId, @Param("id") UUID id, @Param("now") OffsetDateTime now);

    /** Checks whether a notification row (active or already dismissed) is owned by the user. */
    boolean existsByIdAndUserId(UUID id, UUID userId);

    /**
     * Soft-dismisses all non-dismissed notifications for a user.
     *
     * @return number of rows updated
     */
    @Modifying
    @Query(
            value =
                    """
                    UPDATE notifications
                    SET dismissed_at = :now
                    WHERE user_id = :userId
                        AND dismissed_at IS NULL
                    """,
            nativeQuery = true)
    int dismissAll(@Param("userId") UUID userId, @Param("now") OffsetDateTime now);

    /**
     * Deletes notification rows strictly older than the cutoff timestamp up to the limit.
     *
     * @param cutoff strict creation time cutoff
     * @param limit maximum rows to delete
     * @return number of deleted rows
     */
    @Modifying
    @Query(
            value =
                    """
                    DELETE FROM notifications
                    WHERE id IN (
                            SELECT id FROM notifications
                            WHERE created_at < :cutoff
                            ORDER BY created_at ASC
                            LIMIT :limit
                    )
                    """,
            nativeQuery = true)
    int deleteCreatedBefore(@Param("cutoff") OffsetDateTime cutoff, @Param("limit") int limit);
}
