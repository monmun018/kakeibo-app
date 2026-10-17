package kakeibo.contexts.imports.mail.infrastructure.gmail;

import com.google.api.client.http.HttpRequest;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import kakeibo.contexts.imports.mail.application.port.EmailSliceExpiredException;

/** Thread-confined deadline budget applied to each low-level Gmail HTTP request. */
final class GmailRequestBudget {
  private static final int MAX_CONNECT_MILLIS = 5_000;
  private static final int MAX_READ_MILLIS = 30_000;
  private final ThreadLocal<OffsetDateTime> deadline = new ThreadLocal<>();
  private final Clock clock;

  GmailRequestBudget(Clock clock) {
    this.clock = clock;
  }

  /**
   * Runs one SDK call under a deadline, translating in-flight socket timeouts at or after the slice
   * deadline into {@link EmailSliceExpiredException}, and always clears the thread-local budget.
   */
  <T> T call(OffsetDateTime sliceDeadline, IoCallable<T> action) throws IOException {
    // Step 1: Bind the slice deadline to the current worker thread and ensure budget remains
    deadline.set(sliceDeadline);
    try {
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
