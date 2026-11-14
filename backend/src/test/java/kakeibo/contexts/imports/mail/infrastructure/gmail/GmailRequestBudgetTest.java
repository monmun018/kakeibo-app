package kakeibo.contexts.imports.mail.infrastructure.gmail;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.google.api.client.http.GenericUrl;
import com.google.api.client.http.HttpRequest;
import com.google.api.client.http.javanet.NetHttpTransport;
import java.io.IOException;
import java.net.SocketTimeoutException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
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
                                            throw new SocketTimeoutException("Read timed out");
                                        }))
                .isInstanceOf(EmailSliceExpiredException.class);
    }

    @Test
    void nonTimeoutIoExceptionAtSliceDeadlineIsPreserved() {
        MutableClock clock = new MutableClock(Instant.EPOCH);
        GmailRequestBudget budget = new GmailRequestBudget(clock);
        OffsetDateTime deadline =
                OffsetDateTime.ofInstant(Instant.EPOCH.plusSeconds(60), ZoneOffset.UTC);
        IOException failure = new IOException("HTTP 401 Unauthorized");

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

    @Test
    void quotaUnitTokenBucketSpacesRequestsAccordingToOperationCost() throws Exception {
        MutableClock clock = new MutableClock(Instant.EPOCH);
        List<Duration> recordedSleeps = new ArrayList<>();
        // 6,000 units/minute = 100 units/second => 10ms per quota unit
        GmailRequestBudget budget =
                new GmailRequestBudget(
                        clock,
                        6_000,
                        duration -> {
                            recordedSleeps.add(duration);
                            clock.advance(duration);
                        });
        OffsetDateTime deadline =
                OffsetDateTime.ofInstant(Instant.EPOCH.plusSeconds(60), ZoneOffset.UTC);

        // 1st call (list = 5 units): executes immediately at t=0ms, schedules next slot at t=50ms
        budget.call(deadline, GmailRequestBudget.LIST_QUOTA_UNITS, () -> null);
        // 2nd call (metadata = 20 units): waits 50ms, schedules next slot at t=250ms
        budget.call(deadline, GmailRequestBudget.METADATA_QUOTA_UNITS, () -> null);
        // 3rd call (raw = 60 units): waits 200ms, schedules next slot at t=850ms
        budget.call(deadline, GmailRequestBudget.RAW_QUOTA_UNITS, () -> null);
        // 4th call (raw = 60 units): waits 600ms
        budget.call(deadline, GmailRequestBudget.RAW_QUOTA_UNITS, () -> null);

        assertThat(recordedSleeps)
                .containsExactly(Duration.ofMillis(50), Duration.ofMillis(200), Duration.ofMillis(600));
    }

    @Test
    void quotaUnitReservationFailsFastWithoutSleepingWhenNextSlotReachesSliceDeadline()
            throws Exception {
        MutableClock clock = new MutableClock(Instant.EPOCH);
        AtomicBoolean slept = new AtomicBoolean(false);
        // 6,000 units/minute = 10ms per unit; 60 units reserves 600ms
        GmailRequestBudget budget = new GmailRequestBudget(clock, 6_000, duration -> slept.set(true));
        OffsetDateTime shortDeadline =
                OffsetDateTime.ofInstant(Instant.EPOCH.plusMillis(500), ZoneOffset.UTC);

        // First raw call executes at t=0ms and reserves 600ms (nextAvailableAt = 600ms)
        budget.call(shortDeadline, GmailRequestBudget.RAW_QUOTA_UNITS, () -> null);

        // Second raw call sees nextAvailableAt (600ms) >= shortDeadline (500ms) and fails fast
        assertThatThrownBy(
                        () -> budget.call(shortDeadline, GmailRequestBudget.RAW_QUOTA_UNITS, () -> null))
                .isInstanceOf(EmailSliceExpiredException.class);
        assertThat(slept.get()).isFalse();
    }

    @Test
    void reservationRecomputesRemainingWaitWhenWorkerStartsLate() throws Exception {
        MutableClock clock = new MutableClock(Instant.EPOCH);
        List<Duration> recordedSleeps = new ArrayList<>();
        // 6,000 units/minute = 10ms per unit => 60 units = 600ms
        GmailRequestBudget budget =
                new GmailRequestBudget(
                        clock,
                        6_000,
                        duration -> {
                            recordedSleeps.add(duration);
                            clock.advance(duration);
                        });
        OffsetDateTime deadline =
                OffsetDateTime.ofInstant(Instant.EPOCH.plusMillis(1_000), ZoneOffset.UTC);

        GmailRequestBudget.QuotaReservation first =
                budget.reserve(GmailRequestBudget.RAW_QUOTA_UNITS, deadline);
        GmailRequestBudget.QuotaReservation second =
                budget.reserve(GmailRequestBudget.RAW_QUOTA_UNITS, deadline);

        // Simulate 500ms elapsed before worker executes the second reservation (slot at 600ms)
        clock.advance(Duration.ofMillis(500));
        budget.call(deadline, first, () -> null);
        budget.call(deadline, second, () -> null);

        assertThat(recordedSleeps).containsExactly(Duration.ofMillis(100));
        assertThat(clock.instant()).isEqualTo(Instant.EPOCH.plusMillis(600));
    }

    private static HttpRequest request() throws IOException {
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

        private void advance(Duration duration) {
            now.updateAndGet(value -> value.plus(duration));
        }
    }
}
