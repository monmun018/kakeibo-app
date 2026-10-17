package kakeibo.contexts.imports.mail.infrastructure.gmail;

import com.google.api.client.http.HttpRequest;
import com.google.api.client.http.HttpResponseException;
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
   * deadline into {@link EmailSliceExpiredException} while preserving non-timeout HTTP/transport
   * exceptions, and always clears the thread-local budget.
   */
  <T> T call(OffsetDateTime sliceDeadline, IoCallable<T> action) throws IOException {
    // Step 1: Bind the slice deadline to the current worker thread and ensure budget remains
    deadline.set(sliceDeadline);
    try {
      checkRemaining();
      return action.call();
    } catch (IOException exception) {
      // Step 2: Translate to slice expiry only when an actual timeout occurred at/after deadline
      if (isTimeoutFailure(exception)) {
        checkRemaining();
      }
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

  /**
   * Identifies transport connect/read timeouts caused by the clamped deadline without matching HTTP
   * status responses ({@link HttpResponseException}) or non-timeout I/O errors.
   */
  private boolean isTimeoutFailure(IOException exception) {
    if (exception instanceof HttpResponseException) {
      return false;
    }
    for (Throwable current = exception; current != null; current = current.getCause()) {
      if (current instanceof InterruptedIOException) {
        return true;
      }
    }
    return false;
  }

  private long checkRemaining() {
    OffsetDateTime currentDeadline = deadline.get();
    if (currentDeadline == null) return MAX_READ_MILLIS;
    long remaining = Duration.between(OffsetDateTime.now(clock), currentDeadline).toMillis();
    if (remaining <= 0) throw new EmailSliceExpiredException();
    return remaining;
  }
}
