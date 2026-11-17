package kakeibo.contexts.identity.auth.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.identity.auth.domain.RefreshTokenFamily.Replay;
import kakeibo.contexts.identity.auth.domain.RefreshTokenFamily.ReplayDecision;
import kakeibo.contexts.identity.auth.domain.RefreshTokenFamily.RotationDecision;
import org.junit.jupiter.api.Test;

class RefreshTokenFamilyTest {

    private static final Instant NOW = Instant.parse("2026-08-12T03:00:00Z");
    private static final UUID FAMILY_ID = UUID.fromString("10000000-0000-0000-0000-000000000001");
    private static final UUID TOKEN_ID = UUID.fromString("20000000-0000-0000-0000-000000000002");
    private static final UUID REQUEST_ID = UUID.fromString("30000000-0000-0000-0000-000000000003");

    @Test
    void startsAtGenerationZeroAndCapsIdleExpiryAtTheAbsoluteDeadline() {
        var family = RefreshTokenFamily.start(FAMILY_ID, NOW, Duration.ofDays(10), Duration.ofDays(7));

        assertThat(family.generation()).isZero();
        assertThat(family.idleExpiresAt()).isEqualTo(NOW.plus(Duration.ofDays(7)));
        assertThat(family.absoluteExpiresAt()).isEqualTo(NOW.plus(Duration.ofDays(7)));
    }

    @Test
    void activeFamilyOwnsTheSuccessorGenerationAndExpiryTransition() {
        var family =
                family()
                        .generation(4)
                        .idleExpiresAt(NOW.plus(Duration.ofHours(10)))
                        .absoluteExpiresAt(NOW.plus(Duration.ofHours(12)))
                        .build();

        var transition = family.nextRotation(NOW, Duration.ofHours(24));

        assertThat(family.rotationDecision(NOW)).isEqualTo(RotationDecision.ACTIVE);
        assertThat(transition.successorGeneration()).isEqualTo(5);
        assertThat(transition.nextIdleExpiresAt()).isEqualTo(NOW.plus(Duration.ofHours(12)));
    }

    @Test
    void eligibilityPreservesRevocationReplayAndExpiryPrecedence() {
        var familyRevoked =
                family()
                        .idleExpiresAt(NOW.minusSeconds(1))
                        .absoluteExpiresAt(NOW)
                        .consumedAt(NOW)
                        .tokenRevokedAt(NOW)
                        .familyRevokedAt(NOW)
                        .build();
        var replayRequired =
                family()
                        .idleExpiresAt(NOW.minusSeconds(1))
                        .absoluteExpiresAt(NOW)
                        .consumedAt(NOW)
                        .tokenRevokedAt(NOW)
                        .build();
        var tokenRevoked =
                family()
                        .idleExpiresAt(NOW.minusSeconds(1))
                        .absoluteExpiresAt(NOW)
                        .tokenRevokedAt(NOW)
                        .build();
        var absoluteExpired =
                family().idleExpiresAt(NOW.minusSeconds(1)).absoluteExpiresAt(NOW).build();
        var idleExpired =
                family().idleExpiresAt(NOW.minusSeconds(1)).absoluteExpiresAt(NOW.plusSeconds(1)).build();

        assertThat(familyRevoked.rotationDecision(NOW)).isEqualTo(RotationDecision.FAMILY_REVOKED);
        assertThat(replayRequired.rotationDecision(NOW)).isEqualTo(RotationDecision.REPLAY_REQUIRED);
        assertThat(tokenRevoked.rotationDecision(NOW)).isEqualTo(RotationDecision.TOKEN_REVOKED);
        assertThat(absoluteExpired.rotationDecision(NOW)).isEqualTo(RotationDecision.ABSOLUTE_EXPIRED);
        assertThat(idleExpired.rotationDecision(NOW)).isEqualTo(RotationDecision.IDLE_EXPIRED);
    }

    @Test
    void replayDecisionOwnsMissingMismatchReuseAndExpiryRules() {
        var consumed =
                family()
                        .idleExpiresAt(NOW.plusSeconds(30))
                        .absoluteExpiresAt(NOW.plusSeconds(60))
                        .consumedAt(NOW.minusSeconds(1))
                        .build();
        Optional<Replay> missingReplay = Optional.empty();
        Optional<Replay> mismatchedFamilyReplay =
                Optional.of(new Replay(REQUEST_ID, UUID.randomUUID(), TOKEN_ID, NOW.plusSeconds(30)));
        Optional<Replay> matchingFamilyReplay =
                Optional.of(new Replay(REQUEST_ID, FAMILY_ID, TOKEN_ID, NOW.plusSeconds(30)));
        Optional<Replay> expiredReplay =
                Optional.of(new Replay(REQUEST_ID, FAMILY_ID, TOKEN_ID, NOW));
        Optional<Replay> eligibleReplay =
                Optional.of(new Replay(REQUEST_ID, FAMILY_ID, TOKEN_ID, NOW.plusSeconds(1)));

        assertThat(consumed.replayDecision(REQUEST_ID, missingReplay, NOW))
                .isEqualTo(ReplayDecision.MISSING);
        assertThat(consumed.replayDecision(REQUEST_ID, mismatchedFamilyReplay, NOW))
                .isEqualTo(ReplayDecision.MISMATCH);
        assertThat(consumed.replayDecision(UUID.randomUUID(), matchingFamilyReplay, NOW))
                .isEqualTo(ReplayDecision.REQUEST_MISMATCH);
        assertThat(consumed.replayDecision(REQUEST_ID, expiredReplay, NOW))
                .isEqualTo(ReplayDecision.EXPIRED);
        assertThat(consumed.replayDecision(REQUEST_ID, eligibleReplay, NOW))
                .isEqualTo(ReplayDecision.ELIGIBLE);
    }

    @Test
    void alreadyRevokedFamilyIsNotEligibleForAnotherRevocation() {
        var active =
                family().idleExpiresAt(NOW.plusSeconds(30)).absoluteExpiresAt(NOW.plusSeconds(60)).build();
        var revoked =
                family()
                        .idleExpiresAt(NOW.plusSeconds(30))
                        .absoluteExpiresAt(NOW.plusSeconds(60))
                        .familyRevokedAt(NOW)
                        .build();

        assertThat(active.canRevoke()).isTrue();
        assertThat(revoked.canRevoke()).isFalse();
    }

    @Test
    void supersededFamilyCanStillRevokeItsDevice() {
        var superseded =
                new RefreshTokenFamily(
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        0,
                        NOW.plusSeconds(30),
                        NOW.plusSeconds(30),
                        NOW.plusSeconds(60),
                        NOW,
                        null,
                        NOW,
                        null,
                        UUID.randomUUID(),
                        true,
                        Duration.ofDays(30),
                        Duration.ofDays(90),
                        Duration.ofDays(30));

        assertThat(superseded.canRevoke()).isTrue();
    }

    private static FamilyBuilder family() {
        return new FamilyBuilder();
    }

    /**
     * Fluent builder for {@link RefreshTokenFamily} fixtures so lifecycle states remain readable.
     */
    private static final class FamilyBuilder {

        private int generation;
        private Instant idleExpiresAt = NOW.plusSeconds(30);
        private Instant absoluteExpiresAt = NOW.plusSeconds(60);
        private Instant consumedAt;
        private Instant tokenRevokedAt;
        private Instant familyRevokedAt;

        private FamilyBuilder generation(int generation) {
            this.generation = generation;
            return this;
        }

        private FamilyBuilder idleExpiresAt(Instant idleExpiresAt) {
            this.idleExpiresAt = idleExpiresAt;
            return this;
        }

        private FamilyBuilder absoluteExpiresAt(Instant absoluteExpiresAt) {
            this.absoluteExpiresAt = absoluteExpiresAt;
            return this;
        }

        private FamilyBuilder consumedAt(Instant consumedAt) {
            this.consumedAt = consumedAt;
            return this;
        }

        private FamilyBuilder tokenRevokedAt(Instant tokenRevokedAt) {
            this.tokenRevokedAt = tokenRevokedAt;
            return this;
        }

        private FamilyBuilder familyRevokedAt(Instant familyRevokedAt) {
            this.familyRevokedAt = familyRevokedAt;
            return this;
        }

        private RefreshTokenFamily build() {
            return new RefreshTokenFamily(
                    FAMILY_ID,
                    TOKEN_ID,
                    generation,
                    idleExpiresAt,
                    idleExpiresAt,
                    absoluteExpiresAt,
                    consumedAt,
                    tokenRevokedAt,
                    familyRevokedAt);
        }
    }
}
