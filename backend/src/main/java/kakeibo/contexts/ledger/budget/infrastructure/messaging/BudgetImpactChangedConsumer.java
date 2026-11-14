package kakeibo.contexts.ledger.budget.infrastructure.messaging;

import java.time.YearMonth;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import kakeibo.contexts.ledger.budget.application.BudgetThresholdEvaluator;
import kakeibo.contexts.ledger.transaction.application.TransactionBudgetImpactChangedV1;
import kakeibo.contexts.ledger.transaction.application.TransactionBudgetImpactChangedV1.AffectedBudgetPeriodV1;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * Consumes Ledger transaction budget-impact events and triggers Budget threshold evaluations.
 *
 * <p>Validates incoming message payloads, extracts affected category/month periods, de-duplicates
 * multiple occurrences of the same period, and invokes {@link BudgetThresholdEvaluator} for each
 * unique period.
 */
@Component
public class BudgetImpactChangedConsumer {
    private static final Pattern YEAR_MONTH_PATTERN = Pattern.compile("^\\d{4}-(0[1-9]|1[0-2])$");

    private final ObjectMapper objectMapper;
    private final BudgetThresholdEvaluator evaluator;

    /**
     * Constructs the consumer with required JSON parser and budget threshold evaluator.
     *
     * @param objectMapper JSON serializer/deserializer
     * @param evaluator budget threshold evaluator application service
     */
    public BudgetImpactChangedConsumer(ObjectMapper objectMapper, BudgetThresholdEvaluator evaluator) {
        this.objectMapper = objectMapper;
        this.evaluator = evaluator;
    }

    /**
     * Consumes one {@link TransactionBudgetImpactChangedV1} message from the domain events queue.
     *
     * @param payloadJson raw JSON message payload
     * @throws IllegalArgumentException if the payload is malformed or contains invalid contracts
     */
    @RabbitListener(
            queues = "${app.domain-events.budget-queue:kakeibo.budget.transaction-events}",
            containerFactory = "domainEventsRabbitListenerContainerFactory")
    public void onMessage(String payloadJson) {
        // Step 1: Deserialize incoming payload
        TransactionBudgetImpactChangedV1 event;
        try {
            event = objectMapper.readValue(payloadJson, TransactionBudgetImpactChangedV1.class);
        } catch (Exception ex) {
            throw new IllegalArgumentException("Invalid transaction budget impact changed payload", ex);
        }

        // Step 2: Validate root event attributes
        if (event == null || event.userId() == null) {
            throw new IllegalArgumentException("User ID must not be null in budget impact event");
        }
        if (event.affectedPeriods() == null) {
            throw new IllegalArgumentException(
                    "Affected periods list must not be null in budget impact event");
        }

        // Step 3: Validate each affected period and collect unique pairs
        Set<UniqueBudgetPeriod> uniquePeriods = new LinkedHashSet<>();
        for (AffectedBudgetPeriodV1 period : event.affectedPeriods()) {
            if (period == null || period.categoryId() == null) {
                throw new IllegalArgumentException(
                        "Category ID must not be null in affected budget period");
            }
            if (period.month() == null || !YEAR_MONTH_PATTERN.matcher(period.month()).matches()) {
                throw new IllegalArgumentException(
                        "Invalid budget period month format: " + (period == null ? "null" : period.month()));
            }
            YearMonth yearMonth = YearMonth.parse(period.month());
            uniquePeriods.add(new UniqueBudgetPeriod(period.categoryId(), yearMonth));
        }

        // Step 4: Evaluate each unique affected category-month period
        for (UniqueBudgetPeriod period : uniquePeriods) {
            evaluator.evaluate(event.userId(), period.categoryId(), period.month(), event.occurredAt());
        }
    }

    private record UniqueBudgetPeriod(UUID categoryId, YearMonth month) {}
}
