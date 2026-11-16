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

/** JPA representation of refresh-family lifetime, session policy, device binding, and revocation state. */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "refresh_token_families")
public class RefreshTokenFamilyEntity {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private UserEntity user;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "device_id", nullable = false)
    private AuthDeviceEntity device;

    @Column(nullable = false)
    private boolean trusted;

    @Column(name = "idle_ttl_seconds", nullable = false)
    private long idleTtlSeconds = 86400L;

    @Column(name = "absolute_ttl_seconds", nullable = false)
    private long absoluteTtlSeconds = 604800L;

    @Column(name = "rollover_window_seconds", nullable = false)
    private long rolloverWindowSeconds = 0L;

    @Column(name = "browser_label", nullable = false, length = 120)
    private String browserLabel = "Unknown browser";

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "idle_expires_at", nullable = false)
    private OffsetDateTime idleExpiresAt;

    @Column(name = "absolute_expires_at", nullable = false)
    private OffsetDateTime absoluteExpiresAt;

    @Column(name = "last_rotated_at", nullable = false)
    private OffsetDateTime lastRotatedAt;

    @Column(name = "last_active_at", nullable = false)
    private OffsetDateTime lastActiveAt;

    @Column(name = "revoked_at")
    private OffsetDateTime revokedAt;

    @Column(name = "revocation_reason", length = 80)
    private String revocationReason;

    @Column(name = "successor_family_id")
    private UUID successorFamilyId;
}
