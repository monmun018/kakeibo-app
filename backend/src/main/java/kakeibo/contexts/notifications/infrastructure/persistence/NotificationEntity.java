package kakeibo.contexts.notifications.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** JPA entity representing a durable notification inbox row in the notifications table. */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "notifications")
public class NotificationEntity {

    @Id private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "source_event_id", nullable = false)
    private UUID sourceEventId;

    @Column(name = "notification_type", nullable = false, length = 64)
    private String notificationType;

    @Column(name = "category", nullable = false, length = 32)
    private String category;

    @Column(name = "priority", nullable = false, length = 16)
    private String priority;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "content_params", nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> contentParams;

    @Column(name = "action_type", length = 48)
    private String actionType;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "action_params", nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> actionParams;

    @Column(name = "deduplication_key", nullable = false, length = 255)
    private String deduplicationKey;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "read_at")
    private OffsetDateTime readAt;

    @Column(name = "dismissed_at")
    private OffsetDateTime dismissedAt;
}
