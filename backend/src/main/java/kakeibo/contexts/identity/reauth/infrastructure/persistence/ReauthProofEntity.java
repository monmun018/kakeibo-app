package kakeibo.contexts.identity.reauth.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;
import kakeibo.contexts.identity.auth.infrastructure.persistence.RefreshTokenFamilyEntity;
import kakeibo.contexts.identity.user.infrastructure.persistence.UserEntity;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.UuidGenerator;

/** JPA representation of a single-use step-up re-authentication proof bound to session and action. */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "reauth_proofs")
public class ReauthProofEntity {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private UserEntity user;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "family_id", nullable = false)
    private RefreshTokenFamilyEntity family;

    @Column(nullable = false, length = 64)
    private String action;

    @Column(name = "target_hash", nullable = false, length = 64)
    private String targetHash;

    @Column(name = "proof_hash", nullable = false, unique = true, length = 64)
    private String proofHash;

    @Column(nullable = false, length = 32)
    private String method;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "expires_at", nullable = false)
    private OffsetDateTime expiresAt;

    @Column(name = "consumed_at")
    private OffsetDateTime consumedAt;
}
