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

  /** Strategy for waiting until a reserved quota slot becomes active. */
  @FunctionalInterface
  interface QuotaSleeper {
    void sleep(Duration duration) throws InterruptedException;
  }

  GmailRequestBudget(Clock clock) {
    this.clock = Objects.requireNonNull(clock, "clock must not be null");
    this.nanosPerQuotaUnit = 0L;
    this.sleeper = duration -> {};
  }

  GmailRequestBudget(Clock clock, int quotaUnitsPerMinute) {
    this(clock, quotaUnitsPerMinute, GmailRequestBudget::sleepRealTime);
  }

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
    // Step 1: Bind the slice deadline to the current worker thread and reserve quota units
    deadline.set(sliceDeadline);
    try {
      checkRemaining();
      acquireQuotaUnits(sliceDeadline, quotaUnits);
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
   * Reserves {@code quotaUnits} on the smooth token bucket timeline, throwing {@link
   * EmailSliceExpiredException} immediately without sleeping if the scheduled slot would reach or
   * exceed {@code sliceDeadline}.
   */
  private void acquireQuotaUnits(OffsetDateTime sliceDeadline, int quotaUnits) {
    if (quotaUnits <= 0 || nanosPerQuotaUnit <= 0) {
      return;
    }
    Duration waitDuration;
    synchronized (quotaLock) {
      Instant now = Instant.now(clock);
      Instant scheduledSlot =
          nextAvailableAt == null || now.isAfter(nextAvailableAt) ? now : nextAvailableAt;
      if (sliceDeadline != null && !scheduledSlot.isBefore(sliceDeadline.toInstant())) {
        throw new EmailSliceExpiredException();
      }
      waitDuration = Duration.between(now, scheduledSlot);
      nextAvailableAt = scheduledSlot.plusNanos(quotaUnits * nanosPerQuotaUnit);
    }
    if (!waitDuration.isZero() && !waitDuration.isNegative()) {
      try {
        sleeper.sleep(waitDuration);
      } catch (InterruptedException exception) {
        Thread.currentThread().interrupt();
        throw new EmailSliceExpiredException();
      }
    }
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
