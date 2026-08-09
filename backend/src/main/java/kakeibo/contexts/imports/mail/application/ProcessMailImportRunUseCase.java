package kakeibo.contexts.imports.mail.application;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import kakeibo.contexts.imports.mail.application.port.AuthenticityFailed;
import kakeibo.contexts.imports.mail.application.port.ClaimedRunSlice;
import kakeibo.contexts.imports.mail.application.port.EmailInboxPort;
import kakeibo.contexts.imports.mail.application.port.EmailPage;
import kakeibo.contexts.imports.mail.application.port.EmailSearchRequest;
import kakeibo.contexts.imports.mail.application.port.ExternalEmail;
import kakeibo.contexts.imports.mail.application.port.ExternalEmailMetadata;
import kakeibo.contexts.imports.mail.application.port.FailureClass;
import kakeibo.contexts.imports.mail.application.port.MailImportProvider;
import kakeibo.contexts.imports.mail.application.port.MailImportRunItemStore;
import kakeibo.contexts.imports.mail.application.port.MailImportRunStore;
import kakeibo.contexts.imports.mail.application.port.MessageOutcome;
import kakeibo.contexts.imports.mail.application.port.ParseFailed;
import kakeibo.contexts.imports.mail.application.port.Parsed;
import kakeibo.contexts.imports.mail.application.port.ProviderProcessingResult;
import kakeibo.contexts.imports.mail.application.port.UnsupportedMessageType;
import kakeibo.contexts.imports.mail.domain.run.RunStatus;
import kakeibo.contexts.imports.mail.infrastructure.gmail.GmailPermanentException;
import kakeibo.contexts.imports.mail.infrastructure.gmail.GmailUnavailableException;
import org.springframework.stereotype.Service;

/** Processes one short, fenced Gmail run slice without retaining a transaction across I/O. */
@Service
public class ProcessMailImportRunUseCase {
  private static final int BATCH_SIZE = 50;
  private final MailImportRunStore runs;
  private final MailImportRunItemStore items;
  private final EmailInboxPort inbox;
  private final List<MailImportProvider> providers;
  private final EmailRoutingResolver routing = new EmailRoutingResolver();
  private final Clock clock;
  private final UUID workerId = UUID.randomUUID();
  private final Counter messages;

  public ProcessMailImportRunUseCase(
      MailImportRunStore runs,
      MailImportRunItemStore items,
      EmailInboxPort inbox,
      List<MailImportProvider> providers,
      MeterRegistry registry) {
    this(runs, items, inbox, providers, registry, Clock.systemUTC());
  }

  ProcessMailImportRunUseCase(
      MailImportRunStore runs,
      MailImportRunItemStore items,
      EmailInboxPort inbox,
      List<MailImportProvider> providers,
      MeterRegistry registry,
      Clock clock) {
    this.runs = runs;
    this.items = items;
    this.inbox = inbox;
    this.providers = providers;
    this.clock = clock;
    this.messages =
        Counter.builder("kakeibo_mail_import_messages_total")
            .tag("provider", "unknown")
            .tag("type", "unknown")
            .tag("outcome", "processed")
            .register(registry);
  }

  /** Claims, processes and durably completes at most one page without a surrounding transaction. */
  public void process(UUID runId) {
    OffsetDateTime started = now();
    ClaimedRunSlice slice =
        runs.claimSlice(runId, workerId, started, started.plusSeconds(75)).orElse(null);
    if (slice == null) return;
    try {
      if (expired(slice)) {
        finish(slice, slice.nextPageToken(), RunStatus.PARTIAL);
        return;
      }
      EmailPage page =
          inbox.search(
              new EmailSearchRequest(slice.alias(), slice.window(), slice.nextPageToken()));
      int budget = slice.remainingMessageBudget();
      for (List<String> ids : chunks(page.externalMessageIds())) {
        if (expired(slice) || budget <= 0) {
          finish(slice, page.nextPageToken(), RunStatus.PARTIAL);
          return;
        }
        List<String> eligible = new ArrayList<>();
        for (ExternalEmailMetadata metadata : inbox.getMetadataBatch(ids)) {
          if (metadata.rawSizeBytes() > 10_485_760L
              || routing
                  .resolve(metadata.normalizedDeliveryRecipients())
                  .filter(slice.alias()::equals)
                  .isEmpty()) continue;
          eligible.add(metadata.externalMessageId());
        }
        if (eligible.isEmpty()) continue;
        if (expired(slice)) {
          finish(slice, page.nextPageToken(), RunStatus.PARTIAL);
          return;
        }
        for (ExternalEmail email : inbox.getRawMessageBatch(eligible)) {
          if (expired(slice) || budget-- <= 0) {
            finish(slice, page.nextPageToken(), RunStatus.PARTIAL);
            return;
          }
          ProviderProcessingResult result = process(email);
          if (!items.recordOutcomeInNewTransaction(
              slice,
              email.externalMessageId(),
              email.sourceMessageFingerprint(),
              outcome(result),
              failure(result),
              result instanceof Parsed parsed ? parsed : null)) return;
          messages.increment();
        }
      }
      finish(slice, page.nextPageToken(), RunStatus.SUCCEEDED);
    } catch (GmailUnavailableException transientFailure) {
      retry(slice, FailureClass.GMAIL_TRANSIENT);
    } catch (GmailPermanentException permanentFailure) {
      retry(slice, FailureClass.GMAIL_PERMANENT);
    }
  }

  private ProviderProcessingResult process(ExternalEmail email) {
    return providers.stream()
        .filter(provider -> provider.probe(email).supported())
        .findFirst()
        .map(provider -> provider.process(email))
        .orElse(new UnsupportedMessageType());
  }

  private void retry(ClaimedRunSlice slice, FailureClass failure) {
    int attempt = Math.min(3, slice.processedMessageCount() + 1);
    long delay = Math.min(30L, 1L << Math.max(0, attempt - 1));
    runs.failRetryablyAndReleaseLeaseInNewTransaction(
        slice, attempt, now().plusSeconds(delay), failure);
  }

  private void finish(ClaimedRunSlice slice, String token, RunStatus status) {
    runs.completeAndAppendContinuationInNewTransaction(slice, token, status, now());
  }

  private boolean expired(ClaimedRunSlice slice) {
    return !now().isBefore(slice.sliceDeadline())
        || !now().isBefore(slice.window().receivedBefore().plusMinutes(10));
  }

  private OffsetDateTime now() {
    return OffsetDateTime.now(clock);
  }

  private static List<List<String>> chunks(List<String> values) {
    List<List<String>> chunks = new ArrayList<>();
    for (int i = 0; i < values.size(); i += BATCH_SIZE)
      chunks.add(values.subList(i, Math.min(values.size(), i + BATCH_SIZE)));
    return chunks;
  }

  private static MessageOutcome outcome(ProviderProcessingResult result) {
    if (result instanceof Parsed) return MessageOutcome.CANDIDATE_CREATED;
    if (result instanceof AuthenticityFailed) return MessageOutcome.AUTHENTICITY_FAILED;
    if (result instanceof ParseFailed) return MessageOutcome.PARSE_FAILED;
    return MessageOutcome.UNSUPPORTED_MESSAGE_TYPE;
  }

  private static String failure(ProviderProcessingResult result) {
    return result instanceof ParseFailed ? "PARSE_FAILED" : null;
  }
}
