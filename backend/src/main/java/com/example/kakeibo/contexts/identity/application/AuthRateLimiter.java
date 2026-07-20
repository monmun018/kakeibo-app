package com.example.kakeibo.contexts.identity.application;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

@Component
public class AuthRateLimiter {

    private static final Duration WINDOW = Duration.ofMinutes(10);
    private static final int LOGIN_EMAIL_LIMIT = 5;
    private static final int REGISTRATION_EMAIL_LIMIT = 5;
    private static final int REGISTRATION_CLIENT_LIMIT = 20;

    private final Clock clock;
    private final ConcurrentHashMap<String, Bucket> buckets = new ConcurrentHashMap<>();

    public AuthRateLimiter() {
        this(Clock.systemUTC());
    }

    AuthRateLimiter(Clock clock) {
        this.clock = clock;
    }

    public String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    public synchronized void reserveLogin(String email) {
        Instant now = clock.instant();
        removeExpired(now);
        String key = emailKey("login", email);
        Bucket bucket = buckets.get(key);
        if (isFull(bucket, LOGIN_EMAIL_LIMIT)) {
            throw new AuthRateLimitedException(retryAfterSeconds(bucket, now));
        }
        buckets.compute(key, (ignored, current) -> increment(current, now));
    }

    public synchronized void resetLogin(String email) {
        buckets.remove(emailKey("login", email));
    }

    public synchronized void reserveRegistration(String email, String clientIdentifier) {
        Instant now = clock.instant();
        removeExpired(now);
        String emailKey = emailKey("register", email);
        String clientKey = clientKey(clientIdentifier);
        Bucket emailBucket = buckets.get(emailKey);
        Bucket clientBucket = buckets.get(clientKey);

        long retryAfterSeconds = 0;
        if (isFull(emailBucket, REGISTRATION_EMAIL_LIMIT)) {
            retryAfterSeconds = retryAfterSeconds(emailBucket, now);
        }
        if (isFull(clientBucket, REGISTRATION_CLIENT_LIMIT)) {
            retryAfterSeconds = Math.max(retryAfterSeconds, retryAfterSeconds(clientBucket, now));
        }
        if (retryAfterSeconds > 0) {
            throw new AuthRateLimitedException(retryAfterSeconds);
        }

        buckets.compute(emailKey, (ignored, current) -> increment(current, now));
        buckets.compute(clientKey, (ignored, current) -> increment(current, now));
    }

    private String emailKey(String flow, String email) {
        return flow + ":email:" + digest(normalizeEmail(email));
    }

    private String clientKey(String clientIdentifier) {
        String normalized = clientIdentifier == null || clientIdentifier.isBlank()
                ? "unknown"
                : clientIdentifier.trim();
        return "register:client:" + digest(normalized);
    }

    private String digest(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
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
        long remainingMillis = Duration.between(now, bucket.windowStartedAt().plus(WINDOW)).toMillis();
        return Math.max(1, (remainingMillis + 999) / 1_000);
    }

    private void removeExpired(Instant now) {
        buckets.entrySet().removeIf(entry -> !now.isBefore(entry.getValue().windowStartedAt().plus(WINDOW)));
    }

    private record Bucket(Instant windowStartedAt, int attemptCount) {}
}
