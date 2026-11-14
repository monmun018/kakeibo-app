package kakeibo.contexts.notifications.infrastructure.messaging;

import java.util.Map;
import java.util.regex.Pattern;
import kakeibo.contexts.dataportability.shared.application.ExportJobCompletedV1;
import kakeibo.contexts.dataportability.shared.application.ExportJobFailedV1;
import kakeibo.contexts.imports.mail.application.port.MailImportCandidateReadyV1;
import kakeibo.contexts.ledger.budget.application.BudgetThresholdReachedV1;
import kakeibo.contexts.notifications.application.NotificationProjection;
import kakeibo.contexts.notifications.domain.NotificationActionType;
import kakeibo.contexts.notifications.domain.NotificationCategory;
import kakeibo.contexts.notifications.domain.NotificationPriority;
import kakeibo.contexts.notifications.domain.NotificationType;
import kakeibo.contexts.receipt.application.ReceiptReadyForReviewV1;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * Maps incoming versioned domain facts into structured {@link NotificationProjection}
 * representations.
 *
 * <p>Enforces a closed routing-key switch, deterministic deduplication key generation, enum-backed
 * categorization and priorities, and strict validation of inputs including JSON format, month
 * pattern, and allowed threshold values.
 */
@Component
public class NotificationEventMapper {

    private static final Pattern YEAR_MONTH_PATTERN = Pattern.compile("^\\d{4}-(0[1-9]|1[0-2])$");

    private static final String ROUTE_RECEIPT_READY = "receipt.review.ready.v1";
    private static final String ROUTE_MAIL_CANDIDATE_READY = "mail.candidate.ready.v1";
    private static final String ROUTE_EXPORT_COMPLETED = "export.job.completed.v1";
    private static final String ROUTE_EXPORT_FAILED = "export.job.failed.v1";
    private static final String ROUTE_BUDGET_THRESHOLD = "budget.threshold.reached.v1";

    private static final int THRESHOLD_WARNING = 80;
    private static final int THRESHOLD_LIMIT = 100;

    private final ObjectMapper json;

    /**
     * Constructs the mapper with the required JSON serializer/deserializer.
     *
     * @param json Jackson object mapper for deserializing event payloads
     */
    public NotificationEventMapper(ObjectMapper json) {
        this.json = json;
    }

    /**
     * Maps an incoming AMQP message identified by its routing key and JSON payload to a {@link
     * NotificationProjection}.
     *
     * @param routingKey AMQP routing key representing the event type
     * @param payloadJson raw JSON message payload
     * @return mapped NotificationProjection ready for idempotent persistence
     * @throws IllegalArgumentException if the routing key is unsupported or payload is
     *     malformed/invalid
     */
    public NotificationProjection map(String routingKey, String payloadJson) {
        // Step 1: Validate routing key and payload presence
        if (routingKey == null || routingKey.isBlank()) {
            throw new IllegalArgumentException("Routing key is required");
        }
        if (payloadJson == null) {
            throw new IllegalArgumentException("Payload is required");
        }

        // Step 2: Route through closed switch and deserialize typed event
        return switch (routingKey) {
            case ROUTE_RECEIPT_READY ->
                mapReceiptReady(deserialize(payloadJson, ReceiptReadyForReviewV1.class, routingKey));
            case ROUTE_MAIL_CANDIDATE_READY ->
                mapMailCandidateReady(
                        deserialize(payloadJson, MailImportCandidateReadyV1.class, routingKey));
            case ROUTE_EXPORT_COMPLETED ->
                mapExportCompleted(deserialize(payloadJson, ExportJobCompletedV1.class, routingKey));
            case ROUTE_EXPORT_FAILED ->
                mapExportFailed(deserialize(payloadJson, ExportJobFailedV1.class, routingKey));
            case ROUTE_BUDGET_THRESHOLD ->
                mapBudgetThreshold(deserialize(payloadJson, BudgetThresholdReachedV1.class, routingKey));
            default ->
                throw new IllegalArgumentException("Unsupported notification event route: " + routingKey);
        };
    }

    /**
     * Maps a receipt review ready domain fact to a NotificationProjection.
     *
     * @param event receipt ready domain event
     * @return mapped notification projection
     */
    public NotificationProjection map(ReceiptReadyForReviewV1 event) {
        return mapReceiptReady(event);
    }

    /**
     * Maps a mail import candidate ready domain fact to a NotificationProjection.
     *
     * @param event mail candidate ready domain event
     * @return mapped notification projection
     */
    public NotificationProjection map(MailImportCandidateReadyV1 event) {
        return mapMailCandidateReady(event);
    }

    /**
     * Maps an export job completed domain fact to a NotificationProjection.
     *
     * @param event export completed domain event
     * @return mapped notification projection
     */
    public NotificationProjection map(ExportJobCompletedV1 event) {
        return mapExportCompleted(event);
    }

    /**
     * Maps an export job failed domain fact to a NotificationProjection.
     *
     * @param event export failed domain event
     * @return mapped notification projection
     */
    public NotificationProjection map(ExportJobFailedV1 event) {
        return mapExportFailed(event);
    }

    /**
     * Maps a budget threshold reached domain fact to a NotificationProjection.
     *
     * @param event budget threshold reached domain event
     * @return mapped notification projection
     */
    public NotificationProjection map(BudgetThresholdReachedV1 event) {
        return mapBudgetThreshold(event);
    }

    private NotificationProjection mapReceiptReady(ReceiptReadyForReviewV1 event) {
        if (event == null
                || event.userId() == null
                || event.receiptId() == null
                || event.eventId() == null
                || event.occurredAt() == null) {
            throw new IllegalArgumentException("Invalid receipt ready event: missing required fields");
        }
        String receiptIdStr = event.receiptId().toString();
        return new NotificationProjection(
                event.eventId(),
                event.userId(),
                NotificationType.RECEIPT_READY_FOR_REVIEW,
                NotificationCategory.RECEIPT,
                NotificationPriority.MEDIUM,
                Map.of("receiptId", receiptIdStr),
                NotificationActionType.REVIEW_RECEIPT,
                Map.of("receiptId", receiptIdStr),
                "ocr-ready:" + receiptIdStr,
                event.occurredAt());
    }

    private NotificationProjection mapMailCandidateReady(MailImportCandidateReadyV1 event) {
        if (event == null
                || event.userId() == null
                || event.importCandidateId() == null
                || event.eventId() == null
                || event.occurredAt() == null) {
            throw new IllegalArgumentException(
                    "Invalid mail candidate ready event: missing required fields");
        }
        String candidateIdStr = event.importCandidateId().toString();
        return new NotificationProjection(
                event.eventId(),
                event.userId(),
                NotificationType.MAIL_IMPORT_READY_FOR_REVIEW,
                NotificationCategory.MAIL_IMPORT,
                NotificationPriority.MEDIUM,
                Map.of("importCandidateId", candidateIdStr),
                NotificationActionType.REVIEW_MAIL_IMPORT,
                Map.of("importCandidateId", candidateIdStr),
                "mail-import-review:" + candidateIdStr,
                event.occurredAt());
    }

    private NotificationProjection mapExportCompleted(ExportJobCompletedV1 event) {
        if (event == null
                || event.userId() == null
                || event.exportJobId() == null
                || event.exportType() == null
                || event.eventId() == null
                || event.occurredAt() == null) {
            throw new IllegalArgumentException("Invalid export completed event: missing required fields");
        }
        String exportJobIdStr = event.exportJobId().toString();
        String exportTypeStr = event.exportType().name();
        return new NotificationProjection(
                event.eventId(),
                event.userId(),
                NotificationType.EXPORT_COMPLETED,
                NotificationCategory.EXPORT,
                NotificationPriority.LOW,
                Map.of("exportJobId", exportJobIdStr, "exportType", exportTypeStr),
                NotificationActionType.VIEW_EXPORT_JOB,
                Map.of("exportJobId", exportJobIdStr, "exportType", exportTypeStr),
                "export-completed:" + exportJobIdStr,
                event.occurredAt());
    }

    private NotificationProjection mapExportFailed(ExportJobFailedV1 event) {
        if (event == null
                || event.userId() == null
                || event.exportJobId() == null
                || event.exportType() == null
                || event.eventId() == null
                || event.occurredAt() == null) {
            throw new IllegalArgumentException("Invalid export failed event: missing required fields");
        }
        String exportJobIdStr = event.exportJobId().toString();
        String exportTypeStr = event.exportType().name();
        return new NotificationProjection(
                event.eventId(),
                event.userId(),
                NotificationType.EXPORT_FAILED,
                NotificationCategory.EXPORT,
                NotificationPriority.HIGH,
                Map.of("exportJobId", exportJobIdStr, "exportType", exportTypeStr),
                NotificationActionType.VIEW_EXPORT_JOB,
                Map.of("exportJobId", exportJobIdStr, "exportType", exportTypeStr),
                "export-failed:" + exportJobIdStr,
                event.occurredAt());
    }

    private NotificationProjection mapBudgetThreshold(BudgetThresholdReachedV1 event) {
        if (event == null
                || event.userId() == null
                || event.budgetId() == null
                || event.month() == null
                || event.eventId() == null
                || event.occurredAt() == null) {
            throw new IllegalArgumentException("Invalid budget threshold event: missing required fields");
        }
        if (!YEAR_MONTH_PATTERN.matcher(event.month()).matches()) {
            throw new IllegalArgumentException("Invalid budget period month format: " + event.month());
        }
        if (event.threshold() != THRESHOLD_WARNING && event.threshold() != THRESHOLD_LIMIT) {
            throw new IllegalArgumentException(
                    "Invalid budget threshold: " + event.threshold() + " (must be 80 or 100)");
        }
        String budgetIdStr = event.budgetId().toString();
        return new NotificationProjection(
                event.eventId(),
                event.userId(),
                NotificationType.BUDGET_THRESHOLD_REACHED,
                NotificationCategory.BUDGET,
                NotificationPriority.HIGH,
                Map.of("budgetId", budgetIdStr, "month", event.month(), "threshold", event.threshold()),
                NotificationActionType.VIEW_BUDGET,
                Map.of("budgetId", budgetIdStr, "month", event.month()),
                "budget-threshold:" + budgetIdStr + ":" + event.month() + ":" + event.threshold(),
                event.occurredAt());
    }

    private <T> T deserialize(String payloadJson, Class<T> targetClass, String routingKey) {
        try {
            return json.readValue(payloadJson, targetClass);
        } catch (Exception ex) {
            throw new IllegalArgumentException(
                    "Failed to parse event payload for route: " + routingKey, ex);
        }
    }
}
