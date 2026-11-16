package kakeibo.contexts.identity.reauth.application;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import kakeibo.contexts.identity.auth.application.AuthRateLimitedException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** In-memory fixed-window and cooldown limiter protecting re-authentication verification and email sends. */
@Component
public class ReauthRateLimiter {

    private static final Duration WINDOW = Duration.ofMinutes(10);
    private static final int USER_SEND_LIMIT = 3;
    private static final int IP_SEND_LIMIT = 10;
    private static final int USER_FAILURE_LIMIT = 5;
    private static final int IP_FAILURE_LIMIT = 15;

    private final Clock clock;
    private final Duration resendCooldown;
    private final ConcurrentHashMap<String, Bucket> buckets = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Instant> sendCooldowns = new ConcurrentHashMap<>();

    /** Creates the production re-authentication limiter using configured resend cooldown. */
    @Autowired
    public ReauthRateLimiter(
            @Value("${app.security.reauth.resend-cooldown-seconds:60}") long resendCooldownSeconds) {
        this(Clock.systemUTC(), Duration.ofSeconds(Math.max(1L, resendCooldownSeconds)));
    }

    /** Creates a limiter with explicit clock and cooldown for deterministic tests. */
    ReauthRateLimiter(Clock clock, Duration resendCooldown) {
        this.clock = clock;
        this.resendCooldown = resendCooldown;
    }

    /** Reserves an email challenge send slot enforcing resend cooldown and per-user/IP window limits. */
    public synchronized Instant reserveChallengeSend(UUID userId, String clientIp) {
        Instant now = clock.instant();
        cleanupExpired(now);

        String cooldownKey = "cooldown:" + userId;
        Instant cooldownUntil = sendCooldowns.get(cooldownKey);
        if (cooldownUntil != null && now.isBefore(cooldownUntil)) {
            throw new AuthRateLimitedException(secondsUntil(now, cooldownUntil));
        }

        String userKey = "send:user:" + userId;
        String ipKey = "send:ip:" + digestIp(clientIp);
        Bucket userBucket = buckets.get(userKey);
        Bucket ipBucket = buckets.get(ipKey);

        long retryAfter = 0L;
        if (isFull(userBucket, USER_SEND_LIMIT)) {
            retryAfter = retryAfterSeconds(userBucket, now);
        }
        if (isFull(ipBucket, IP_SEND_LIMIT)) {
            retryAfter = Math.max(retryAfter, retryAfterSeconds(ipBucket, now));
        }
        if (retryAfter > 0L) {
            throw new AuthRateLimitedException(retryAfter);
        }

        buckets.compute(userKey, (ignored, current) -> increment(current, now));
        buckets.compute(ipKey, (ignored, current) -> increment(current, now));
        Instant nextResendAt = now.plus(resendCooldown);
        sendCooldowns.put(cooldownKey, nextResendAt);
        return nextResendAt;
    }

    /** Checks whether verification attempts for {@code userId} or {@code clientIp} are currently throttled. */
    public synchronized void checkVerificationAllowed(UUID userId, String clientIp) {
        Instant now = clock.instant();
        cleanupExpired(now);

        String userKey = "fail:user:" + userId;
        String ipKey = "fail:ip:" + digestIp(clientIp);
        Bucket userBucket = buckets.get(userKey);
        Bucket ipBucket = buckets.get(ipKey);

        long retryAfter = 0L;
        if (isFull(userBucket, USER_FAILURE_LIMIT)) {
            retryAfter = retryAfterSeconds(userBucket, now);
        }
        if (isFull(ipBucket, IP_FAILURE_LIMIT)) {
            retryAfter = Math.max(retryAfter, retryAfterSeconds(ipBucket, now));
        }
        if (retryAfter > 0L) {
            throw new AuthRateLimitedException(retryAfter);
        }
    }

    /** Records a failed password or OTP verification attempt against user and IP buckets. */
    public synchronized void recordVerificationFailure(UUID userId, String clientIp) {
        Instant now = clock.instant();
        cleanupExpired(now);
        buckets.compute("fail:user:" + userId, (ignored, current) -> increment(current, now));
        buckets.compute("fail:ip:" + digestIp(clientIp), (ignored, current) -> increment(current, now));
    }

    /** Clears the user's failure counter after a successful step-up verification. */
    public synchronized void resetVerificationFailures(UUID userId) {
        buckets.remove("fail:user:" + userId);
    }

    private String digestIp(String clientIp) {
        String normalized = clientIp == null || clientIp.isBlank() ? "unknown" : clientIp.trim();
        try {
            byte[] digest =
                    MessageDigest.getInstance("SHA-256").digest(normalized.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is unavailable", ex);
        }
    }

    private Bucket increment(Bucket bucket, Instant now) {
        return bucket == null
                ? new Bucket(now, 1)
                : new Bucket(bucket.windowStartedAt(), bucket.attemptCount() + 1);
    }

    private boolean isFull(Bucket bucket, int limit) {
        return bucket != null && bucket.attemptCount() >= limit;
    }

    private long retryAfterSeconds(Bucket bucket, Instant now) {
        return secondsUntil(now, bucket.windowStartedAt().plus(WINDOW));
    }

    private long secondsUntil(Instant now, Instant target) {
        long millis = Duration.between(now, target).toMillis();
        return Math.max(1L, (millis + 999L) / 1000L);
    }

    private void cleanupExpired(Instant now) {
        buckets.entrySet().removeIf(e -> !now.isBefore(e.getValue().windowStartedAt().plus(WINDOW)));
        sendCooldowns.entrySet().removeIf(e -> !now.isBefore(e.getValue()));
    }

    private record Bucket(Instant windowStartedAt, int attemptCount) {}
}
