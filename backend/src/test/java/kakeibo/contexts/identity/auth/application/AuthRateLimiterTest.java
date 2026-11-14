package kakeibo.contexts.identity.auth.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.Field;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AuthRateLimiterTest {

    private static final Instant WINDOW_START = Instant.parse("2026-07-19T00:00:00Z");

    @Test
    void sixthLoginAttemptIsRejectedWithoutRawEmailInTheKey() throws Exception {
        AuthRateLimiter limiter = limiterAtWindowStart();

        for (int attempt = 0; attempt < 5; attempt++) {
            limiter.reserveLogin("  User@Example.COM ");
        }

        assertThatThrownBy(() -> limiter.reserveLogin("user@example.com"))
                .isInstanceOfSatisfying(
                        AuthRateLimitedException.class,
                        ex -> assertThat(ex.retryAfterSeconds()).isEqualTo(600L));
        assertThat(bucketKeys(limiter))
                .allMatch(key -> key.matches("login:email:[0-9a-f]{64}"))
                .noneMatch(key -> key.contains("user@example.com") || key.contains("User@Example.COM"));
    }

    @Test
    void emailNormalizationUsesTrimAndLocaleRoot() {
        Locale previous = Locale.getDefault();
        Locale.setDefault(Locale.forLanguageTag("tr"));
        try {
            AuthRateLimiter limiter = limiterAtWindowStart();

            assertThat(limiter.normalizeEmail("  I@EXAMPLE.COM ")).isEqualTo("i@example.com");
        } finally {
            Locale.setDefault(previous);
        }
    }

    @Test
    void successfulLoginResetStartsAFreshBucket() {
        AuthRateLimiter limiter = limiterAtWindowStart();
        for (int attempt = 0; attempt < 5; attempt++) {
            limiter.reserveLogin("user@example.com");
        }

        limiter.resetLogin(" USER@example.com ");

        assertThatCode(
                        () -> {
                            for (int attempt = 0; attempt < 5; attempt++) {
                                limiter.reserveLogin("user@example.com");
                            }
                        })
                .doesNotThrowAnyException();
    }

    @Test
    void expiredWindowRestartsAtTheFirstAttempt() {
        MutableClock clock = new MutableClock(WINDOW_START);
        AuthRateLimiter limiter = new AuthRateLimiter(clock);
        for (int attempt = 0; attempt < 5; attempt++) {
            limiter.reserveLogin("user@example.com");
        }

        clock.advance(Duration.ofMinutes(10));

        assertThatCode(() -> limiter.reserveLogin("user@example.com")).doesNotThrowAnyException();
    }

    @Test
    void retryDurationUsesCeilingOfRemainingWindow() {
        MutableClock clock = new MutableClock(WINDOW_START);
        AuthRateLimiter limiter = new AuthRateLimiter(clock);
        for (int attempt = 0; attempt < 5; attempt++) {
            limiter.reserveLogin("user@example.com");
        }
        clock.advance(Duration.ofMillis(1));

        assertThatThrownBy(() -> limiter.reserveLogin("user@example.com"))
                .isInstanceOfSatisfying(
                        AuthRateLimitedException.class,
                        ex -> assertThat(ex.retryAfterSeconds()).isEqualTo(600L));
    }

    @Test
    void sixthRegistrationForOneEmailIsRejected() {
        AuthRateLimiter limiter = limiterAtWindowStart();
        for (int attempt = 0; attempt < 5; attempt++) {
            limiter.reserveRegistration("user@example.com", "client-" + attempt);
        }

        assertThatThrownBy(() -> limiter.reserveRegistration(" USER@example.com ", "another-client"))
                .isInstanceOf(AuthRateLimitedException.class);
    }

    @Test
    void twentyFirstRegistrationForOneClientIsRejected() {
        AuthRateLimiter limiter = limiterAtWindowStart();
        for (int attempt = 0; attempt < 20; attempt++) {
            limiter.reserveRegistration("user-" + attempt + "@example.com", " 203.0.113.9 ");
        }

        assertThatThrownBy(() -> limiter.reserveRegistration("last@example.com", "203.0.113.9"))
                .isInstanceOf(AuthRateLimitedException.class);
    }

    @Test
    void rejectedRegistrationDoesNotPartiallyConsumeTheOtherBucket() {
        AuthRateLimiter limiter = limiterAtWindowStart();
        for (int attempt = 0; attempt < 5; attempt++) {
            limiter.reserveRegistration("blocked@example.com", "client-" + attempt);
        }
        assertThatThrownBy(() -> limiter.reserveRegistration("blocked@example.com", "shared-client"))
                .isInstanceOf(AuthRateLimitedException.class);

        assertThatCode(
                        () -> {
                            for (int attempt = 0; attempt < 20; attempt++) {
                                limiter.reserveRegistration("allowed-" + attempt + "@example.com", "shared-client");
                            }
                        })
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> limiter.reserveRegistration("overflow@example.com", "shared-client"))
                .isInstanceOf(AuthRateLimitedException.class);
    }

    private AuthRateLimiter limiterAtWindowStart() {
        return new AuthRateLimiter(Clock.fixed(WINDOW_START, ZoneOffset.UTC));
    }

    @SuppressWarnings("unchecked")
    private Map<String, ?> buckets(AuthRateLimiter limiter) throws Exception {
        Field field = AuthRateLimiter.class.getDeclaredField("buckets");
        field.setAccessible(true);
        return (Map<String, ?>) field.get(limiter);
    }

    private Iterable<String> bucketKeys(AuthRateLimiter limiter) throws Exception {
        return buckets(limiter).keySet();
    }

    private static final class MutableClock extends Clock {
        private Instant instant;

        private MutableClock(Instant instant) {
            this.instant = instant;
        }

        private void advance(Duration duration) {
            instant = instant.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }
}
