package kakeibo.contexts.identity.auth.application;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.identity.auth.application.RefreshTokenRepository.FamilyRevocation;
import kakeibo.contexts.identity.auth.application.RefreshTokenRepository.LockedRefreshToken;
import kakeibo.contexts.identity.auth.application.RefreshTokenRepository.NewTokenFamily;
import kakeibo.contexts.identity.auth.application.RefreshTokenRepository.RotationCommit;
import kakeibo.contexts.identity.auth.application.RefreshTokenRepository.RotationReplay;
import kakeibo.contexts.identity.user.domain.IdentityUser;
import kakeibo.platform.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import tools.jackson.databind.ObjectMapper;

class RefreshTokenRotationServiceTest {

    private static final Instant NOW = Instant.parse("2026-07-19T08:00:00Z");
    private static final UUID USER_ID = UUID.fromString("10000000-0000-0000-0000-000000000001");
    private static final UUID FAMILY_ID = UUID.fromString("20000000-0000-0000-0000-000000000002");
    private static final UUID TOKEN_ID = UUID.fromString("30000000-0000-0000-0000-000000000003");
    private static final UUID TOKEN_JTI = UUID.fromString("40000000-0000-0000-0000-000000000004");
    private static final UUID REQUEST_ID = UUID.fromString("50000000-0000-0000-0000-000000000005");
    private static final Instant ABSOLUTE_EXPIRES_AT = NOW.plus(Duration.ofDays(5));

    private final RefreshTokenRepository store = mock(RefreshTokenRepository.class);
    private final RefreshTokenHasher hasher = new RefreshTokenHasher();
    private final RefreshReplayCipher replayCipher =
            new RefreshReplayCipher(Base64.getEncoder().encodeToString(new byte[32]), "v1");
    private final JwtService jwtService =
            new JwtService("rotation-test-secret", 3600, 604800, Clock.fixed(NOW, ZoneOffset.UTC));

    private RefreshTokenRotationService service;
    private String rawToken;

    @BeforeEach
    void setUp() {
        rawToken =
                jwtService.generateRefreshToken(
                        USER_ID,
                        "rotation@example.com",
                        "USER",
                        TOKEN_JTI,
                        FAMILY_ID,
                        0,
                        NOW.plus(Duration.ofHours(22)));
        when(store.lockByTokenHash(hasher.hash(rawToken)))
                .thenReturn(
                        Optional.of(
                                tokenState()
                                        .idleExpiresAt(NOW.plus(Duration.ofHours(22)))
                                        .absoluteExpiresAt(ABSOLUTE_EXPIRES_AT)
                                        .build()));

        service =
                new RefreshTokenRotationService(
                        store,
                        hasher,
                        replayCipher,
                        jwtService,
                        new ObjectMapper(),
                        Clock.fixed(NOW, ZoneOffset.UTC),
                        Duration.ofHours(24),
                        Duration.ofDays(7),
                        Duration.ofSeconds(120));
    }

    @Test
    void rotatesAnActiveTokenIntoOneSuccessorAndStoresEncryptedReplay() {
        RefreshTokenRotationService.IssuedTokenSet issued =
                service.rotate(rawToken, REQUEST_ID, "correlation-1");

        assertThat(issued.familyId()).isEqualTo(FAMILY_ID);
        assertThat(issued.generation()).isEqualTo(1);
        assertThat(issued.absoluteExpiresAt()).isEqualTo(ABSOLUTE_EXPIRES_AT);
        assertThat(issued.idleExpiresAt()).isEqualTo(NOW.plus(Duration.ofHours(24)));

        ArgumentCaptor<RotationCommit> commitCaptor = ArgumentCaptor.forClass(RotationCommit.class);
        verify(store).commitRotation(commitCaptor.capture());
        RotationCommit commit = commitCaptor.getValue();
        assertThat(commit.parentTokenId()).isEqualTo(TOKEN_ID);
        assertThat(commit.familyId()).isEqualTo(FAMILY_ID);
        assertThat(commit.successorGeneration()).isEqualTo(1);
        assertThat(commit.successorTokenHash()).isEqualTo(hasher.hash(issued.refreshToken()));
        assertThat(commit.parentConsumedAt()).isEqualTo(NOW);
        assertThat(commit.familyIdleExpiresAt()).isEqualTo(NOW.plus(Duration.ofHours(24)));
        assertThat(commit.familyAbsoluteExpiresAt()).isEqualTo(ABSOLUTE_EXPIRES_AT);
        assertThat(commit.replayExpiresAt()).isEqualTo(NOW.plusSeconds(120));

        byte[] decrypted =
                replayCipher.decrypt(
                        REQUEST_ID,
                        TOKEN_ID,
                        FAMILY_ID,
                        new RefreshReplayCipher.EncryptedReplay(
                                commit.replayKeyVersion(),
                                Base64.getEncoder().encodeToString(commit.replayNonce()),
                                Base64.getEncoder().encodeToString(commit.replayCiphertext())));
        assertThat(new String(decrypted, StandardCharsets.UTF_8))
                .contains(issued.accessToken(), issued.refreshToken(), FAMILY_ID.toString());
    }

    @Test
    void createsGenerationZeroFamilyWithIdleAndAbsoluteDeadlines() {
        IdentityUser user =
                new IdentityUser(
                        USER_ID,
                        "rotation@example.com",
                        "Rotation User",
                        "password-hash",
                        null,
                        "USER",
                        "VND",
                        OffsetDateTime.now(),
                        OffsetDateTime.now());

        RefreshTokenRotationService.IssuedTokenSet issued = service.createFamily(user);

        assertThat(issued.generation()).isZero();
        assertThat(issued.idleExpiresAt()).isEqualTo(NOW.plus(Duration.ofHours(24)));
        assertThat(issued.absoluteExpiresAt()).isEqualTo(NOW.plus(Duration.ofDays(7)));
        ArgumentCaptor<NewTokenFamily> familyCaptor = ArgumentCaptor.forClass(NewTokenFamily.class);
        verify(store).createFamily(familyCaptor.capture());
        NewTokenFamily created = familyCaptor.getValue();
        assertThat(created.familyId()).isEqualTo(issued.familyId());
        assertThat(created.tokenHash()).isEqualTo(hasher.hash(issued.refreshToken()));
        assertThat(created.generation()).isZero();
        assertThat(created.idleExpiresAt()).isEqualTo(issued.idleExpiresAt());
        assertThat(created.absoluteExpiresAt()).isEqualTo(issued.absoluteExpiresAt());
        assertThat(jwtService.parseRefreshClaims(issued.refreshToken()).get("fid", String.class))
                .isEqualTo(issued.familyId().toString());
    }

    @Test
    void logoutRevokesOnlyTheFamilyResolvedFromItsRefreshToken() {
        service.revokeFamily(rawToken, "logout", "correlation-logout");

        ArgumentCaptor<FamilyRevocation> revocation = ArgumentCaptor.forClass(FamilyRevocation.class);
        verify(store).revokeFamily(revocation.capture());
        assertThat(revocation.getValue().familyId()).isEqualTo(FAMILY_ID);
        assertThat(revocation.getValue().reason()).isEqualTo("logout");
    }

    @Test
    void returnsTheExactPriorResponseForTheSameRequestWithinReplayTtl() {
        RefreshTokenRotationService.IssuedTokenSet first =
                service.rotate(rawToken, REQUEST_ID, "correlation-1");
        ArgumentCaptor<RotationCommit> initialCommit = ArgumentCaptor.forClass(RotationCommit.class);
        verify(store).commitRotation(initialCommit.capture());
        RotationCommit committed = initialCommit.getValue();
        clearInvocations(store);
        stubConsumedTokenWithReplay(committed, committed.replayExpiresAt());

        RefreshTokenRotationService.IssuedTokenSet replayed =
                service.rotate(rawToken, REQUEST_ID, "correlation-2");

        assertThat(replayed).isEqualTo(first);
        verify(store, never()).commitRotation(ArgumentMatchers.any());
        verify(store, never()).revokeFamily(ArgumentMatchers.any());
    }

    @Test
    void revokesOnlyTheAffectedFamilyWhenTheSameRequestReplayHasExpired() {
        RotationCommit committed = createInitialRotation();
        clearInvocations(store);
        stubConsumedTokenWithReplay(committed, NOW.minusSeconds(1));

        assertThatThrownBy(() -> service.rotate(rawToken, REQUEST_ID, "correlation-expired"))
                .isInstanceOfSatisfying(
                        RefreshGrantException.class,
                        exception ->
                                assertThat(exception.code())
                                        .isEqualTo(RefreshGrantException.Code.IDEMPOTENCY_REPLAY_EXPIRED));

        ArgumentCaptor<FamilyRevocation> revocation = ArgumentCaptor.forClass(FamilyRevocation.class);
        verify(store).revokeFamily(revocation.capture());
        assertThat(revocation.getValue().familyId()).isEqualTo(FAMILY_ID);
    }

    @Test
    void revokesOnlyTheAffectedFamilyWhenAConsumedTokenUsesADifferentRequestId() {
        RotationCommit committed = createInitialRotation();
        clearInvocations(store);
        stubConsumedTokenWithReplay(committed, committed.replayExpiresAt());
        UUID differentRequestId = UUID.fromString("70000000-0000-0000-0000-000000000007");

        assertThatThrownBy(() -> service.rotate(rawToken, differentRequestId, "correlation-reuse"))
                .isInstanceOfSatisfying(
                        RefreshGrantException.class,
                        exception ->
                                assertThat(exception.code())
                                        .isEqualTo(RefreshGrantException.Code.TOKEN_REUSE_DETECTED));

        ArgumentCaptor<FamilyRevocation> revocation = ArgumentCaptor.forClass(FamilyRevocation.class);
        verify(store).revokeFamily(revocation.capture());
        assertThat(revocation.getValue().familyId()).isEqualTo(FAMILY_ID);
        assertThat(revocation.getValue().familyId())
                .isNotEqualTo(UUID.fromString("80000000-0000-0000-0000-000000000008"));
    }

    @Test
    void rejectsIdleAndAbsoluteExpiryWithDistinctCodes() {
        when(store.lockByTokenHash(hasher.hash(rawToken)))
                .thenReturn(
                        Optional.of(
                                tokenState()
                                        .idleExpiresAt(NOW.minusSeconds(1))
                                        .absoluteExpiresAt(ABSOLUTE_EXPIRES_AT)
                                        .build()));
        assertCode(RefreshGrantException.Code.SESSION_IDLE_EXPIRED);

        when(store.lockByTokenHash(hasher.hash(rawToken)))
                .thenReturn(
                        Optional.of(
                                tokenState()
                                        .idleExpiresAt(NOW.minusSeconds(1))
                                        .absoluteExpiresAt(NOW)
                                        .build()));
        assertCode(RefreshGrantException.Code.SESSION_ABSOLUTE_EXPIRED);
    }

    private RotationCommit createInitialRotation() {
        service.rotate(rawToken, REQUEST_ID, "correlation-1");
        ArgumentCaptor<RotationCommit> captor = ArgumentCaptor.forClass(RotationCommit.class);
        verify(store).commitRotation(captor.capture());
        return captor.getValue();
    }

    private void stubConsumedTokenWithReplay(RotationCommit committed, Instant replayExpiresAt) {
        when(store.lockByTokenHash(hasher.hash(rawToken)))
                .thenReturn(
                        Optional.of(
                                tokenState()
                                        .idleExpiresAt(NOW.plus(Duration.ofHours(24)))
                                        .absoluteExpiresAt(ABSOLUTE_EXPIRES_AT)
                                        .consumedAt(NOW)
                                        .build()));
        when(store.findReplayByConsumedTokenId(TOKEN_ID))
                .thenReturn(
                        Optional.of(
                                new RotationReplay(
                                        committed.requestId(),
                                        committed.parentTokenId(),
                                        committed.familyId(),
                                        committed.replayKeyVersion(),
                                        committed.replayNonce(),
                                        committed.replayCiphertext(),
                                        replayExpiresAt)));
    }

    private void assertCode(RefreshGrantException.Code expected) {
        assertThatThrownBy(() -> service.rotate(rawToken, REQUEST_ID, "correlation-expiry"))
                .isInstanceOfSatisfying(
                        RefreshGrantException.class,
                        exception -> assertThat(exception.code()).isEqualTo(expected));
    }

    private static TokenStateBuilder tokenState() {
        return new TokenStateBuilder();
    }

    /**
     * Fluent builder for {@link LockedRefreshToken} test fixtures with explicit field names.
     */
    private static final class TokenStateBuilder {

        private Instant idleExpiresAt = NOW.plus(Duration.ofHours(24));
        private Instant absoluteExpiresAt = ABSOLUTE_EXPIRES_AT;
        private Instant consumedAt;

        private TokenStateBuilder idleExpiresAt(Instant idleExpiresAt) {
            this.idleExpiresAt = idleExpiresAt;
            return this;
        }

        private TokenStateBuilder absoluteExpiresAt(Instant absoluteExpiresAt) {
            this.absoluteExpiresAt = absoluteExpiresAt;
            return this;
        }

        private TokenStateBuilder consumedAt(Instant consumedAt) {
            this.consumedAt = consumedAt;
            return this;
        }

        private LockedRefreshToken build() {
            return new LockedRefreshToken(
                    TOKEN_ID,
                    FAMILY_ID,
                    USER_ID,
                    "rotation@example.com",
                    "USER",
                    TOKEN_JTI,
                    0,
                    idleExpiresAt,
                    idleExpiresAt,
                    absoluteExpiresAt,
                    consumedAt,
                    null,
                    null);
        }
    }
}
