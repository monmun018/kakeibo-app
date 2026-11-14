package kakeibo.contexts.imports.mail.infrastructure.messaging;

import kakeibo.contexts.imports.mail.application.MailCandidateCommandService;
import kakeibo.contexts.ledger.transaction.application.TransactionDeletedV1;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/** Consumes only Ledger deletion events; malformed payloads dead-letter without requeueing. */
@Component
public class TransactionDeletedConsumer {
    private final ObjectMapper json;
    private final MailCandidateCommandService candidates;

    public TransactionDeletedConsumer(ObjectMapper json, MailCandidateCommandService candidates) {
        this.json = json;
        this.candidates = candidates;
    }

    /** Delegates idempotent state change to the review service and rejects malformed contracts. */
    @RabbitListener(
            queues =
                    "${mail-import.messaging.transaction-deleted-queue:kakeibo.mail-import.transaction-deleted}",
            containerFactory = "mailImportRabbitListenerContainerFactory")
    public void onMessage(String payload) {
        try {
            candidates.onTransactionDeleted(json.readValue(payload, TransactionDeletedV1.class));
        } catch (Exception exception) {
            throw new IllegalArgumentException("Invalid transaction deletion payload", exception);
        }
    }
}
