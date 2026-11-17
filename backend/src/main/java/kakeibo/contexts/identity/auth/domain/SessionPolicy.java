package kakeibo.contexts.identity.auth.domain;

import java.time.Duration;
import java.util.Objects;

/** Session lifetime policy persisted on a refresh-token family at creation time. */
public record SessionPolicy(
        boolean trusted,
        Duration idleLifetime,
        Duration absoluteLifetime,
        Duration rolloverWindow) {

    /** Validates positive idle/absolute lifetimes and a non-negative rollover window. */
    public SessionPolicy {
        requirePositive(idleLifetime, "Idle lifetime");
        requirePositive(absoluteLifetime, "Absolute lifetime");
        Objects.requireNonNull(rolloverWindow, "Rollover window is required");
        if (rolloverWindow.isNegative()) {
            throw new IllegalArgumentException("Rollover window must not be negative");
        }
    }

    /** Builds a standard non-persistent browser session policy without automatic rollover. */
    public static SessionPolicy standard(Duration idleLifetime, Duration absoluteLifetime) {
        return new SessionPolicy(false, idleLifetime, absoluteLifetime, Duration.ZERO);
    }

    /** Builds a trusted-device persistent policy with automatic rollover inside {@code rolloverWindow}. */
    public static SessionPolicy trusted(
            Duration idleLifetime, Duration absoluteLifetime, Duration rolloverWindow) {
        return new SessionPolicy(true, idleLifetime, absoluteLifetime, rolloverWindow);
    }

    private static void requirePositive(Duration duration, String label) {
        Objects.requireNonNull(duration, label + " is required");
        if (duration.isZero() || duration.isNegative()) {
            throw new IllegalArgumentException(label + " must be positive");
        }
    }
}
