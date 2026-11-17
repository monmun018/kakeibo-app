package kakeibo.contexts.identity.reauth.application;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Clock;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import kakeibo.contexts.identity.auth.application.AuthRateLimitedException;
import org.junit.jupiter.api.Test;

class ReauthRateLimiterTest {

    @Test
    void reservesOnlyFiveConcurrentAttemptsForOneUser() throws Exception {
        ReauthRateLimiter limiter = new ReauthRateLimiter(Clock.systemUTC(), Duration.ofSeconds(60));
        UUID userId = UUID.randomUUID();
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger accepted = new AtomicInteger();
        AtomicInteger rejected = new AtomicInteger();
        try (var executor = Executors.newFixedThreadPool(20)) {
            for (int index = 0; index < 20; index++) {
                executor.submit(
                        () -> {
                            start.await();
                            try {
                                limiter.reserveVerificationAttempt(userId, "127.0.0.1");
                                accepted.incrementAndGet();
                            } catch (AuthRateLimitedException exception) {
                                rejected.incrementAndGet();
                            }
                            return null;
                        });
            }
            start.countDown();
        }
        assertEquals(5, accepted.get());
        assertEquals(15, rejected.get());
    }
}
