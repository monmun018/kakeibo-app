package kakeibo.contexts.identity.auth.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;
import kakeibo.contexts.identity.user.infrastructure.persistence.UserEntity;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** JPA representation of a browser session device spanning one or more sequential token families. */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "auth_devices")
public class AuthDeviceEntity {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private UserEntity user;

    @Column(nullable = false)
    private boolean trusted;

    @Column(name = "browser_label", nullable = false, length = 120)
    private String browserLabel = "Unknown browser";

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "last_active_at", nullable = false)
    private OffsetDateTime lastActiveAt;

    @Column(name = "revoked_at")
    private OffsetDateTime revokedAt;

    @Column(name = "revocation_reason", length = 80)
    private String revocationReason;
}
