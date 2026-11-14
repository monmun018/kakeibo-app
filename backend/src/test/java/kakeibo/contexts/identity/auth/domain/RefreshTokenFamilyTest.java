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
                family(4, NOW.plus(Duration.ofHours(10)), NOW.plus(Duration.ofHours(12)), null, null, null);

        var transition = family.nextRotation(NOW, Duration.ofHours(24));

        assertThat(family.rotationDecision(NOW)).isEqualTo(RotationDecision.ACTIVE);
        assertThat(transition.successorGeneration()).isEqualTo(5);
        assertThat(transition.nextIdleExpiresAt()).isEqualTo(NOW.plus(Duration.ofHours(12)));
    }

    @Test
    void eligibilityPreservesRevocationReplayAndExpiryPrecedence() {
        assertThat(family(0, NOW.minusSeconds(1), NOW, NOW, NOW, NOW).rotationDecision(NOW))
                .isEqualTo(RotationDecision.FAMILY_REVOKED);
        assertThat(family(0, NOW.minusSeconds(1), NOW, NOW, NOW, null).rotationDecision(NOW))
                .isEqualTo(RotationDecision.REPLAY_REQUIRED);
        assertThat(family(0, NOW.minusSeconds(1), NOW, null, NOW, null).rotationDecision(NOW))
                .isEqualTo(RotationDecision.TOKEN_REVOKED);
        assertThat(family(0, NOW.minusSeconds(1), NOW, null, null, null).rotationDecision(NOW))
                .isEqualTo(RotationDecision.ABSOLUTE_EXPIRED);
        assertThat(
                        family(0, NOW.minusSeconds(1), NOW.plusSeconds(1), null, null, null)
                                .rotationDecision(NOW))
                .isEqualTo(RotationDecision.IDLE_EXPIRED);
    }

    @Test
    void replayDecisionOwnsMissingMismatchReuseAndExpiryRules() {
        var consumed =
                family(0, NOW.plusSeconds(30), NOW.plusSeconds(60), NOW.minusSeconds(1), null, null);

        assertThat(consumed.replayDecision(REQUEST_ID, Optional.empty(), NOW))
                .isEqualTo(ReplayDecision.MISSING);
        assertThat(
                        consumed.replayDecision(
                                REQUEST_ID,
                                Optional.of(
                                        new Replay(REQUEST_ID, UUID.randomUUID(), TOKEN_ID, NOW.plusSeconds(30))),
                                NOW))
                .isEqualTo(ReplayDecision.MISMATCH);
        assertThat(
                        consumed.replayDecision(
                                UUID.randomUUID(),
                                Optional.of(new Replay(REQUEST_ID, FAMILY_ID, TOKEN_ID, NOW.plusSeconds(30))),
                                NOW))
                .isEqualTo(ReplayDecision.REQUEST_MISMATCH);
        assertThat(
                        consumed.replayDecision(
                                REQUEST_ID, Optional.of(new Replay(REQUEST_ID, FAMILY_ID, TOKEN_ID, NOW)), NOW))
                .isEqualTo(ReplayDecision.EXPIRED);
        assertThat(
                        consumed.replayDecision(
                                REQUEST_ID,
                                Optional.of(new Replay(REQUEST_ID, FAMILY_ID, TOKEN_ID, NOW.plusSeconds(1))),
                                NOW))
                .isEqualTo(ReplayDecision.ELIGIBLE);
    }

    @Test
    void alreadyRevokedFamilyIsNotEligibleForAnotherRevocation() {
        assertThat(family(0, NOW.plusSeconds(30), NOW.plusSeconds(60), null, null, null).canRevoke())
                .isTrue();
        assertThat(family(0, NOW.plusSeconds(30), NOW.plusSeconds(60), null, null, NOW).canRevoke())
                .isFalse();
    }

    private RefreshTokenFamily family(
            int generation,
            Instant idleExpiresAt,
            Instant absoluteExpiresAt,
            Instant consumedAt,
            Instant tokenRevokedAt,
            Instant familyRevokedAt) {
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
