package kakeibo.contexts.imports.mail.infrastructure.gmail;

import com.google.api.client.http.HttpRequest;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Objects;
import kakeibo.contexts.imports.mail.application.port.EmailSliceExpiredException;

/**
 * Thread-confined deadline budget and smooth Gmail API quota-unit token bucket applied to each
 * low-level Gmail HTTP request.
 */
final class GmailRequestBudget {
    static final int LIST_QUOTA_UNITS = 5;
    static final int METADATA_QUOTA_UNITS = 20;
    static final int RAW_QUOTA_UNITS = 60;
    static final int DEFAULT_QUOTA_UNITS_PER_MINUTE =
            5_400; // 90% of Google's 6,000 quota units/minute per-user limit

    private static final int MAX_CONNECT_MILLIS = 5_000;
    private static final int MAX_READ_MILLIS = 30_000;
    private static final long NANOS_PER_MINUTE = 60_000_000_000L;
    private static final long NANOS_PER_MILLI = 1_000_000L;

    private final ThreadLocal<OffsetDateTime> deadline = new ThreadLocal<>();
    private final Clock clock;
    private final long nanosPerQuotaUnit;
    private final QuotaSleeper sleeper;
    private final Object quotaLock = new Object();
    private Instant nextAvailableAt;

    /** Strategy for awaiting a previously reserved quota slot. */
    @FunctionalInterface
    interface QuotaReservation {
        /**
         * Awaits arrival of the scheduled quota slot.
         *
         * @throws EmailSliceExpiredException if interrupted while waiting for the slot
         */
        void awaitSlot();
    }

    /** Strategy for waiting until a reserved quota slot becomes active. */
    @FunctionalInterface
    interface QuotaSleeper {
        void sleep(Duration duration) throws InterruptedException;
    }

    /**
     * Creates an unthrottled budget that enforces only slice deadlines (disables quota-unit pacing,
     * intended for tests).
     */
    GmailRequestBudget(Clock clock) {
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
        this.nanosPerQuotaUnit = 0L;
        this.sleeper = duration -> {};
    }

    /**
     * Creates a quota-paced budget using real-time thread sleeping; non-positive {@code
     * quotaUnitsPerMinute} falls back to {@link #DEFAULT_QUOTA_UNITS_PER_MINUTE}.
     */
    GmailRequestBudget(Clock clock, int quotaUnitsPerMinute) {
        this(clock, quotaUnitsPerMinute, GmailRequestBudget::sleepRealTime);
    }

    /**
     * Creates a quota-paced budget with a custom {@link QuotaSleeper} for deterministic wait
     * handling; non-positive {@code quotaUnitsPerMinute} falls back to {@link
     * #DEFAULT_QUOTA_UNITS_PER_MINUTE}.
     */
    GmailRequestBudget(Clock clock, int quotaUnitsPerMinute, QuotaSleeper sleeper) {
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
        int effectiveUnitsPerMinute =
                quotaUnitsPerMinute <= 0 ? DEFAULT_QUOTA_UNITS_PER_MINUTE : quotaUnitsPerMinute;
        this.nanosPerQuotaUnit = NANOS_PER_MINUTE / effectiveUnitsPerMinute;
        this.sleeper = Objects.requireNonNull(sleeper, "sleeper must not be null");
    }

    /**
     * Runs one SDK call under a deadline without consuming quota units (used by tests or zero-unit
     * probes).
     */
    <T> T call(OffsetDateTime sliceDeadline, IoCallable<T> action) throws IOException {
        return call(sliceDeadline, 0, action);
    }

    /**
     * Reserves the required Gmail API quota units against the smooth token bucket, waits until the
     * reserved slot arrives (failing fast with {@link EmailSliceExpiredException} if the slot falls
     * at or after {@code sliceDeadline}), and runs the SDK call under the remaining deadline budget.
     */
    <T> T call(OffsetDateTime sliceDeadline, int quotaUnits, IoCallable<T> action)
            throws IOException {
        QuotaReservation reservation = reserve(quotaUnits, sliceDeadline);
        return call(sliceDeadline, reservation, action);
    }

    /**
     * Runs an SDK call using a previously acquired {@link QuotaReservation}, awaiting the reserved
     * quota slot and executing under the thread-confined slice deadline budget.
     */
    <T> T call(OffsetDateTime sliceDeadline, QuotaReservation reservation, IoCallable<T> action)
            throws IOException {
        // Step 1: Bind the slice deadline to the current worker thread and wait for reserved slot
        deadline.set(sliceDeadline);
        try {
            checkRemaining();
            reservation.awaitSlot();
            checkRemaining();
            return action.call();
        } catch (InterruptedIOException exception) {
            // Step 2: Re-verify remaining slice budget so deadline-induced timeouts become slice expiry
            checkRemaining();
            throw exception;
        } finally {
            // Step 3: Clear thread-local deadline state after the request finishes
            deadline.remove();
        }
    }

    /**
     * Reserves {@code quotaUnits} on the smooth token bucket timeline in FIFO order, throwing {@link
     * EmailSliceExpiredException} immediately without sleeping if the scheduled slot would reach or
     * exceed {@code sliceDeadline}.
     *
     * @param quotaUnits the cost in Gmail quota units
     * @param sliceDeadline the optional slice deadline
     * @return a {@link QuotaReservation} to await when the executing thread is ready to make the HTTP
     *     call
     */
    QuotaReservation reserve(int quotaUnits, OffsetDateTime sliceDeadline) {
        if (quotaUnits <= 0 || nanosPerQuotaUnit <= 0) {
            return () -> {};
        }
        // Step 1: Calculate the next available timeline slot under thread synchronization
        final Instant scheduledSlot;
        synchronized (quotaLock) {
            Instant now = Instant.now(clock);
            scheduledSlot =
                    nextAvailableAt == null || now.isAfter(nextAvailableAt) ? now : nextAvailableAt;
            if (sliceDeadline != null && !scheduledSlot.isBefore(sliceDeadline.toInstant())) {
                throw new EmailSliceExpiredException();
            }
            nextAvailableAt = scheduledSlot.plusNanos(quotaUnits * nanosPerQuotaUnit);
        }

        // Step 2: Recompute remaining wait time when the worker starts to avoid oversleeping
        return () -> {
            Duration remainingWait = Duration.between(Instant.now(clock), scheduledSlot);
            if (!remainingWait.isZero() && !remainingWait.isNegative()) {
                try {
                    sleeper.sleep(remainingWait);
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    throw new EmailSliceExpiredException();
                }
            }
        };
    }

    private static void sleepRealTime(Duration duration) throws InterruptedException {
        long millis = duration.toMillis();
        int nanos = (int) (duration.toNanosPart() % NANOS_PER_MILLI);
        Thread.sleep(millis, nanos);
    }

    @FunctionalInterface
    interface IoCallable<T> {
        T call() throws IOException;
    }

    /** Applies positive remaining time, capped independently for connect and read. */
    void initialize(HttpRequest request) {
        OffsetDateTime currentDeadline = deadline.get();
        if (currentDeadline == null) {
            request.setConnectTimeout(MAX_CONNECT_MILLIS);
            request.setReadTimeout(MAX_READ_MILLIS);
            return;
        }
        long remaining = checkRemaining();
        request.setConnectTimeout((int) Math.min(MAX_CONNECT_MILLIS, remaining));
        request.setReadTimeout((int) Math.min(MAX_READ_MILLIS, remaining));
    }

    private long checkRemaining() {
        OffsetDateTime currentDeadline = deadline.get();
        if (currentDeadline == null) return MAX_READ_MILLIS;
        long remaining = Duration.between(OffsetDateTime.now(clock), currentDeadline).toMillis();
        if (remaining <= 0) throw new EmailSliceExpiredException();
        return remaining;
    }
}
