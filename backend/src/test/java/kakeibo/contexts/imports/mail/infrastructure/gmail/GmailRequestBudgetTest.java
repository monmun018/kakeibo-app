package kakeibo.contexts.imports.mail.infrastructure.gmail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.google.api.client.http.GenericUrl;
import com.google.api.client.http.HttpRequest;
import com.google.api.client.http.javanet.NetHttpTransport;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;
import kakeibo.contexts.imports.mail.application.port.EmailSliceExpiredException;
import org.junit.jupiter.api.Test;

class GmailRequestBudgetTest {
  @Test
  void laterSerializedRequestGetsShrinkingTimeoutAndExpiredBudgetStartsNoRequest()
      throws Exception {
    MutableClock clock = new MutableClock(Instant.EPOCH);
    GmailRequestBudget budget = new GmailRequestBudget(clock);
    OffsetDateTime deadline =
        OffsetDateTime.ofInstant(Instant.EPOCH.plusSeconds(60), ZoneOffset.UTC);
    HttpRequest first = request();
    HttpRequest later = request();

    budget.call(
        deadline,
        () -> {
          budget.initialize(first);
          return null;
        });
    clock.advanceSeconds(40);
    budget.call(
        deadline,
        () -> {
          budget.initialize(later);
          return null;
        });

    assertThat(first.getConnectTimeout()).isEqualTo(5_000);
    assertThat(first.getReadTimeout()).isEqualTo(30_000);
    assertThat(later.getConnectTimeout()).isEqualTo(5_000);
    assertThat(later.getReadTimeout()).isEqualTo(20_000);
    clock.advanceSeconds(20);
    assertThatThrownBy(() -> budget.call(deadline, () -> null))
        .isInstanceOf(EmailSliceExpiredException.class);

    HttpRequest afterFinally = request();
    budget.initialize(afterFinally);
    assertThat(afterFinally.getReadTimeout()).isEqualTo(30_000);
  }

  @Test
  void ioExceptionAfterSliceDeadlineExpiresTranslatesToSliceExpiredException() {
    MutableClock clock = new MutableClock(Instant.EPOCH);
    GmailRequestBudget budget = new GmailRequestBudget(clock);
    OffsetDateTime deadline =
        OffsetDateTime.ofInstant(Instant.EPOCH.plusSeconds(60), ZoneOffset.UTC);

    assertThatThrownBy(
            () ->
                budget.call(
                    deadline,
                    () -> {
                      clock.advanceSeconds(60);
                      throw new java.net.SocketTimeoutException("Read timed out");
                    }))
        .isInstanceOf(EmailSliceExpiredException.class);
  }

  @Test
  void nonTimeoutIoExceptionAtSliceDeadlineIsPreserved() {
    MutableClock clock = new MutableClock(Instant.EPOCH);
    GmailRequestBudget budget = new GmailRequestBudget(clock);
    OffsetDateTime deadline =
        OffsetDateTime.ofInstant(Instant.EPOCH.plusSeconds(60), ZoneOffset.UTC);
    java.io.IOException failure = new java.io.IOException("HTTP 401 Unauthorized");

    assertThatThrownBy(
            () ->
                budget.call(
                    deadline,
                    () -> {
                      clock.advanceSeconds(60);
                      throw failure;
                    }))
        .isSameAs(failure);
  }

  private static HttpRequest request() throws java.io.IOException {
    return new NetHttpTransport()
        .createRequestFactory()
        .buildGetRequest(new GenericUrl("http://localhost"));
  }

  private static final class MutableClock extends Clock {
    private final AtomicReference<Instant> now;

    private MutableClock(Instant now) {
      this.now = new AtomicReference<>(now);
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
      return now.get();
    }

    private void advanceSeconds(long seconds) {
      now.updateAndGet(value -> value.plusSeconds(seconds));
    }
  }
}
