package kakeibo.contexts.notifications.infrastructure.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;
import kakeibo.contexts.dataportability.shared.application.ExportJobCompletedV1;
import kakeibo.contexts.dataportability.shared.application.ExportJobFailedV1;
import kakeibo.contexts.dataportability.shared.domain.ExportType;
import kakeibo.contexts.imports.mail.application.port.MailImportCandidateReadyV1;
import kakeibo.contexts.ledger.budget.application.BudgetThresholdReachedV1;
import kakeibo.contexts.notifications.application.NotificationProjection;
import kakeibo.contexts.notifications.domain.NotificationActionType;
import kakeibo.contexts.notifications.domain.NotificationCategory;
import kakeibo.contexts.notifications.domain.NotificationPriority;
import kakeibo.contexts.notifications.domain.NotificationType;
import kakeibo.contexts.receipt.application.ReceiptReadyForReviewV1;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.ObjectMapper;

/** Unit tests for {@link NotificationEventMapper}. */
class NotificationEventMapperTest {

    private static final UUID EVENT_ID = UUID.fromString("018d3b5c-4f11-7a2e-8c33-111111111111");
    private static final UUID USER_ID = UUID.fromString("018d3b5c-4f11-7a2e-8c33-222222222222");
    private static final UUID RECEIPT_ID = UUID.fromString("018d3b5c-4f11-7a2e-8c33-333333333333");
    private static final UUID CANDIDATE_ID = UUID.fromString("018d3b5c-4f11-7a2e-8c33-444444444444");
    private static final UUID EXPORT_JOB_ID = UUID.fromString("018d3b5c-4f11-7a2e-8c33-555555555555");
    private static final UUID BUDGET_ID = UUID.fromString("018d3b5c-4f11-7a2e-8c33-666666666666");
    private static final OffsetDateTime OCCURRED_AT =
            OffsetDateTime.of(2026, 8, 30, 10, 15, 30, 0, ZoneOffset.UTC);

    private ObjectMapper objectMapper;
    private NotificationEventMapper mapper;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        mapper = new NotificationEventMapper(objectMapper);
    }

    @Test
    void mapsReceiptReadyForReviewWithExactRouteAndDeduplicationKey() throws Exception {
        ReceiptReadyForReviewV1 event =
                new ReceiptReadyForReviewV1(EVENT_ID, USER_ID, RECEIPT_ID, OCCURRED_AT);
        String payload = objectMapper.writeValueAsString(event);

        NotificationProjection projection = mapper.map("receipt.review.ready.v1", payload);

        assertThat(projection.sourceEventId()).isEqualTo(EVENT_ID);
        assertThat(projection.userId()).isEqualTo(USER_ID);
        assertThat(projection.type()).isEqualTo(NotificationType.RECEIPT_READY_FOR_REVIEW);
        assertThat(projection.category()).isEqualTo(NotificationCategory.RECEIPT);
        assertThat(projection.priority()).isEqualTo(NotificationPriority.MEDIUM);
        assertThat(projection.deduplicationKey()).isEqualTo("ocr-ready:" + RECEIPT_ID);
        assertThat(projection.actionType()).isEqualTo(NotificationActionType.REVIEW_RECEIPT);
        assertThat(projection.actionParams())
                .containsExactlyEntriesOf(Map.of("receiptId", RECEIPT_ID.toString()));
        assertThat(projection.contentParams())
                .containsExactlyEntriesOf(Map.of("receiptId", RECEIPT_ID.toString()));
        assertThat(projection.createdAt()).isEqualTo(OCCURRED_AT);
    }

    @Test
    void mapsMailImportCandidateReadyWithExactRouteAndDeduplicationKey() throws Exception {
        MailImportCandidateReadyV1 event =
                new MailImportCandidateReadyV1(EVENT_ID, USER_ID, CANDIDATE_ID, OCCURRED_AT);
        String payload = objectMapper.writeValueAsString(event);

        NotificationProjection projection = mapper.map("mail.candidate.ready.v1", payload);

        assertThat(projection.sourceEventId()).isEqualTo(EVENT_ID);
        assertThat(projection.userId()).isEqualTo(USER_ID);
        assertThat(projection.type()).isEqualTo(NotificationType.MAIL_IMPORT_READY_FOR_REVIEW);
        assertThat(projection.category()).isEqualTo(NotificationCategory.MAIL_IMPORT);
        assertThat(projection.priority()).isEqualTo(NotificationPriority.MEDIUM);
        assertThat(projection.deduplicationKey()).isEqualTo("mail-import-review:" + CANDIDATE_ID);
        assertThat(projection.actionType()).isEqualTo(NotificationActionType.REVIEW_MAIL_IMPORT);
        assertThat(projection.actionParams())
                .containsExactlyEntriesOf(Map.of("importCandidateId", CANDIDATE_ID.toString()));
        assertThat(projection.contentParams())
                .containsExactlyEntriesOf(Map.of("importCandidateId", CANDIDATE_ID.toString()));
        assertThat(projection.createdAt()).isEqualTo(OCCURRED_AT);
    }

    @Test
    void mapsExportJobCompletedWithExactRouteAndDeduplicationKey() throws Exception {
        ExportJobCompletedV1 event =
                new ExportJobCompletedV1(EVENT_ID, USER_ID, EXPORT_JOB_ID, ExportType.BACKUP, OCCURRED_AT);
        String payload = objectMapper.writeValueAsString(event);

        NotificationProjection projection = mapper.map("export.job.completed.v1", payload);

        assertThat(projection.sourceEventId()).isEqualTo(EVENT_ID);
        assertThat(projection.userId()).isEqualTo(USER_ID);
        assertThat(projection.type()).isEqualTo(NotificationType.EXPORT_COMPLETED);
        assertThat(projection.category()).isEqualTo(NotificationCategory.EXPORT);
        assertThat(projection.priority()).isEqualTo(NotificationPriority.LOW);
        assertThat(projection.deduplicationKey()).isEqualTo("export-completed:" + EXPORT_JOB_ID);
        assertThat(projection.actionType()).isEqualTo(NotificationActionType.VIEW_EXPORT_JOB);
        assertThat(projection.actionParams())
                .containsExactlyEntriesOf(
                        Map.of("exportJobId", EXPORT_JOB_ID.toString(), "exportType", "BACKUP"));
        assertThat(projection.contentParams())
                .containsExactlyEntriesOf(
                        Map.of("exportJobId", EXPORT_JOB_ID.toString(), "exportType", "BACKUP"));
        assertThat(projection.createdAt()).isEqualTo(OCCURRED_AT);
    }

    @Test
    void mapsExportJobFailedWithExactRouteAndDeduplicationKey() throws Exception {
        ExportJobFailedV1 event =
                new ExportJobFailedV1(
                        EVENT_ID, USER_ID, EXPORT_JOB_ID, ExportType.TRANSACTIONS, OCCURRED_AT);
        String payload = objectMapper.writeValueAsString(event);

        NotificationProjection projection = mapper.map("export.job.failed.v1", payload);

        assertThat(projection.sourceEventId()).isEqualTo(EVENT_ID);
        assertThat(projection.userId()).isEqualTo(USER_ID);
        assertThat(projection.type()).isEqualTo(NotificationType.EXPORT_FAILED);
        assertThat(projection.category()).isEqualTo(NotificationCategory.EXPORT);
        assertThat(projection.priority()).isEqualTo(NotificationPriority.HIGH);
        assertThat(projection.deduplicationKey()).isEqualTo("export-failed:" + EXPORT_JOB_ID);
        assertThat(projection.actionType()).isEqualTo(NotificationActionType.VIEW_EXPORT_JOB);
        assertThat(projection.actionParams())
                .containsExactlyEntriesOf(
                        Map.of("exportJobId", EXPORT_JOB_ID.toString(), "exportType", "TRANSACTIONS"));
        assertThat(projection.contentParams())
                .containsExactlyEntriesOf(
                        Map.of("exportJobId", EXPORT_JOB_ID.toString(), "exportType", "TRANSACTIONS"));
        assertThat(projection.createdAt()).isEqualTo(OCCURRED_AT);
    }

    @Test
    void mapsBudgetThresholdReached80WithExactRouteAndDeduplicationKey() throws Exception {
        BudgetThresholdReachedV1 event =
                new BudgetThresholdReachedV1(EVENT_ID, USER_ID, BUDGET_ID, "2026-08", 80, OCCURRED_AT);
        String payload = objectMapper.writeValueAsString(event);

        NotificationProjection projection = mapper.map("budget.threshold.reached.v1", payload);

        assertThat(projection.sourceEventId()).isEqualTo(EVENT_ID);
        assertThat(projection.userId()).isEqualTo(USER_ID);
        assertThat(projection.type()).isEqualTo(NotificationType.BUDGET_THRESHOLD_REACHED);
        assertThat(projection.category()).isEqualTo(NotificationCategory.BUDGET);
        assertThat(projection.priority()).isEqualTo(NotificationPriority.HIGH);
        assertThat(projection.deduplicationKey())
                .isEqualTo("budget-threshold:" + BUDGET_ID + ":2026-08:80");
        assertThat(projection.actionType()).isEqualTo(NotificationActionType.VIEW_BUDGET);
        assertThat(projection.actionParams())
                .containsExactlyEntriesOf(Map.of("budgetId", BUDGET_ID.toString(), "month", "2026-08"));
        assertThat(projection.contentParams())
                .containsExactlyEntriesOf(
                        Map.of("budgetId", BUDGET_ID.toString(), "month", "2026-08", "threshold", 80));
        assertThat(projection.createdAt()).isEqualTo(OCCURRED_AT);
    }

    @Test
    void mapsBudgetThresholdReached100WithExactRouteAndDeduplicationKey() throws Exception {
        BudgetThresholdReachedV1 event =
                new BudgetThresholdReachedV1(EVENT_ID, USER_ID, BUDGET_ID, "2026-08", 100, OCCURRED_AT);
        String payload = objectMapper.writeValueAsString(event);

        NotificationProjection projection = mapper.map("budget.threshold.reached.v1", payload);

        assertThat(projection.sourceEventId()).isEqualTo(EVENT_ID);
        assertThat(projection.userId()).isEqualTo(USER_ID);
        assertThat(projection.type()).isEqualTo(NotificationType.BUDGET_THRESHOLD_REACHED);
        assertThat(projection.category()).isEqualTo(NotificationCategory.BUDGET);
        assertThat(projection.priority()).isEqualTo(NotificationPriority.HIGH);
        assertThat(projection.deduplicationKey())
                .isEqualTo("budget-threshold:" + BUDGET_ID + ":2026-08:100");
        assertThat(projection.actionType()).isEqualTo(NotificationActionType.VIEW_BUDGET);
        assertThat(projection.actionParams())
                .containsExactlyEntriesOf(Map.of("budgetId", BUDGET_ID.toString(), "month", "2026-08"));
        assertThat(projection.contentParams())
                .containsExactlyEntriesOf(
                        Map.of("budgetId", BUDGET_ID.toString(), "month", "2026-08", "threshold", 100));
        assertThat(projection.createdAt()).isEqualTo(OCCURRED_AT);
    }

    @Test
    void storesNoRenderedTitleMessageCtaOrUrl() throws Exception {
        ReceiptReadyForReviewV1 event =
                new ReceiptReadyForReviewV1(EVENT_ID, USER_ID, RECEIPT_ID, OCCURRED_AT);
        String payload = objectMapper.writeValueAsString(event);

        NotificationProjection projection = mapper.map("receipt.review.ready.v1", payload);

        assertThat(projection.contentParams().keySet())
                .noneMatch(k -> k.equalsIgnoreCase("title") || k.equalsIgnoreCase("message"));
        assertThat(projection.actionParams().keySet())
                .noneMatch(
                        k ->
                                k.equalsIgnoreCase("url")
                                        || k.equalsIgnoreCase("actionUrl")
                                        || k.equalsIgnoreCase("cta"));
    }

    @Test
    void rejectsUnsupportedRoutingKey() {
        assertThatThrownBy(() -> mapper.map("unsupported.event.v1", "{}"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unsupported notification event route: unsupported.event.v1");
    }

    @Test
    void rejectsNullOrEmptyRoutingKey() {
        assertThatThrownBy(() -> mapper.map(null, "{}"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Routing key is required");

        assertThatThrownBy(() -> mapper.map("", "{}"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Routing key is required");
    }

    @Test
    void rejectsNullPayload() {
        assertThatThrownBy(() -> mapper.map("receipt.review.ready.v1", null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Payload is required");
    }

    @Test
    void rejectsMalformedJsonPayload() {
        assertThatThrownBy(() -> mapper.map("receipt.review.ready.v1", "{malformed-json"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Failed to parse event payload for route: receipt.review.ready.v1");
    }

    @ParameterizedTest
    @ValueSource(strings = {"2026-8", "2026-13", "2026-00", "2026/08", "invalid", ""})
    void rejectsInvalidBudgetMonth(String invalidMonth) throws Exception {
        BudgetThresholdReachedV1 event =
                new BudgetThresholdReachedV1(EVENT_ID, USER_ID, BUDGET_ID, invalidMonth, 80, OCCURRED_AT);
        String payload = objectMapper.writeValueAsString(event);

        assertThatThrownBy(() -> mapper.map("budget.threshold.reached.v1", payload))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Invalid budget period month format");
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 50, 79, 81, 99, 101, -80})
    void rejectsBudgetThresholdOtherThan80Or100(int invalidThreshold) throws Exception {
        BudgetThresholdReachedV1 event =
                new BudgetThresholdReachedV1(
                        EVENT_ID, USER_ID, BUDGET_ID, "2026-08", invalidThreshold, OCCURRED_AT);
        String payload = objectMapper.writeValueAsString(event);

        assertThatThrownBy(() -> mapper.map("budget.threshold.reached.v1", payload))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Invalid budget threshold: " + invalidThreshold);
    }

    @Test
    void rejectsEventWithNullRequiredFields() {
        String payloadMissingUser =
                """
                {"eventId":"018d3b5c-4f11-7a2e-8c33-111111111111","receiptId":"018d3b5c-4f11-7a2e-8c33-333333333333","occurredAt":"2026-08-30T10:15:30Z"}
                """;

        assertThatThrownBy(() -> mapper.map("receipt.review.ready.v1", payloadMissingUser))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
