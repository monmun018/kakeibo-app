package kakeibo.contexts.imports.mail.application;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import kakeibo.contexts.imports.mail.application.port.AuthenticityFailed;
import kakeibo.contexts.imports.mail.application.port.ClaimedRunSlice;
import kakeibo.contexts.imports.mail.application.port.EmailInboxPermanentException;
import kakeibo.contexts.imports.mail.application.port.EmailInboxPort;
import kakeibo.contexts.imports.mail.application.port.EmailInboxUnavailableException;
import kakeibo.contexts.imports.mail.application.port.EmailPage;
import kakeibo.contexts.imports.mail.application.port.EmailRequestControl;
import kakeibo.contexts.imports.mail.application.port.EmailSearchRequest;
import kakeibo.contexts.imports.mail.application.port.EmailSliceExpiredException;
import kakeibo.contexts.imports.mail.application.port.ExternalEmail;
import kakeibo.contexts.imports.mail.application.port.ExternalEmailFetchResult;
import kakeibo.contexts.imports.mail.application.port.ExternalEmailMetadata;
import kakeibo.contexts.imports.mail.application.port.FailureClass;
import kakeibo.contexts.imports.mail.application.port.MailImportConnectionStore;
import kakeibo.contexts.imports.mail.application.port.MailImportMessageLimits;
import kakeibo.contexts.imports.mail.application.port.MailImportProvider;
import kakeibo.contexts.imports.mail.application.port.MailImportRunItemStore;
import kakeibo.contexts.imports.mail.application.port.MailImportRunStore;
import kakeibo.contexts.imports.mail.application.port.MessageOutcome;
import kakeibo.contexts.imports.mail.application.port.OversizedExternalEmail;
import kakeibo.contexts.imports.mail.application.port.ParseFailed;
import kakeibo.contexts.imports.mail.application.port.Parsed;
import kakeibo.contexts.imports.mail.application.port.ProviderProcessingResult;
import kakeibo.contexts.imports.mail.application.port.RecordOutcomeResult;
import kakeibo.contexts.imports.mail.application.port.UnsupportedMessageType;
import kakeibo.contexts.imports.mail.domain.run.RunStatus;
import kakeibo.platform.config.MailImportProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/** Processes one short, fenced Gmail run slice without retaining a transaction across I/O. */
@Service
public class ProcessMailImportRunUseCase {
  private static final int BATCH_SIZE = 50;
  private final MailImportRunStore runs;
  private final MailImportRunItemStore items;
  private final EmailInboxPort inbox;
  private final List<MailImportProvider> providers;
  private final MailImportConnectionStore connections;
  private final EmailRoutingResolver routing = new EmailRoutingResolver();
  private final Clock clock;
  private final UUID workerId = UUID.randomUUID();
  private final Counter messages;
  private final Random random;
  private final MailImportProperties properties;

  public ProcessMailImportRunUseCase(
      MailImportRunStore runs,
      MailImportRunItemStore items,
      EmailInboxPort inbox,
      List<MailImportProvider> providers,
      MeterRegistry registry) {
    this(
        runs,
        items,
        inbox,
        providers,
        null,
        registry,
        Clock.systemUTC(),
        new Random(),
        new MailImportProperties());
  }

  @Autowired
  public ProcessMailImportRunUseCase(
      MailImportRunStore runs,
      MailImportRunItemStore items,
      EmailInboxPort inbox,
      List<MailImportProvider> providers,
      MailImportConnectionStore connections,
      MeterRegistry registry,
      MailImportProperties properties) {
    this(
        runs,
        items,
        inbox,
        providers,
        connections,
        registry,
        Clock.systemUTC(),
        new Random(),
        properties);
  }

  ProcessMailImportRunUseCase(
      MailImportRunStore runs,
      MailImportRunItemStore items,
      EmailInboxPort inbox,
      List<MailImportProvider> providers,
      MeterRegistry registry,
      Clock clock) {
    this(
        runs,
        items,
        inbox,
        providers,
        null,
        registry,
        clock,
        new Random(),
        new MailImportProperties());
  }

  ProcessMailImportRunUseCase(
      MailImportRunStore runs,
      MailImportRunItemStore items,
      EmailInboxPort inbox,
      List<MailImportProvider> providers,
      MeterRegistry registry,
      Clock clock,
      Random random) {
    this(runs, items, inbox, providers, null, registry, clock, random, new MailImportProperties());
  }

  ProcessMailImportRunUseCase(
      MailImportRunStore runs,
      MailImportRunItemStore items,
      EmailInboxPort inbox,
      List<MailImportProvider> providers,
      MailImportConnectionStore connections,
      MeterRegistry registry,
      Clock clock) {
    this(
        runs,
        items,
        inbox,
        providers,
        connections,
        registry,
        clock,
        new Random(),
        new MailImportProperties());
  }

  ProcessMailImportRunUseCase(
      MailImportRunStore runs,
      MailImportRunItemStore items,
      EmailInboxPort inbox,
      List<MailImportProvider> providers,
      MeterRegistry registry,
      Clock clock,
      MailImportProperties properties) {
    this(runs, items, inbox, providers, null, registry, clock, new Random(), properties);
  }

  private ProcessMailImportRunUseCase(
      MailImportRunStore runs,
      MailImportRunItemStore items,
      EmailInboxPort inbox,
      List<MailImportProvider> providers,
      MailImportConnectionStore connections,
      MeterRegistry registry,
      Clock clock,
      Random random,
      MailImportProperties properties) {
    this.runs = runs;
    this.items = items;
    this.inbox = inbox;
    this.providers = providers;
    this.connections = connections;
    this.clock = clock;
    this.random = random;
    this.properties = properties;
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
      if (slice.remainingMessageBudget() == 0) {
        finish(slice, null, RunStatus.PARTIAL);
        return;
      }
      if (expired(slice)) {
        finish(slice, slice.nextPageToken(), RunStatus.PARTIAL);
        return;
      }
      EmailPage page =
          inbox.search(
              new EmailSearchRequest(
                  forwardingAddress(slice.alias()), slice.window(), slice.nextPageToken()),
              control(slice));
      int budget = slice.remainingMessageBudget();
      for (List<String> ids : chunks(page.externalMessageIds())) {
        if (!renewIfNeeded(slice)) return;
        if (expired(slice) || budget <= 0) {
          finishPartialPage(slice);
          return;
        }
        List<String> eligible = new ArrayList<>();
        for (ExternalEmailMetadata metadata : inbox.getMetadataBatch(ids, control(slice))) {
          if (expired(slice)) {
            finishAtBoundary(slice);
            return;
          }
          if (budget <= 0) {
            finish(slice, null, RunStatus.PARTIAL);
            return;
          }
          if (metadata.rawSizeBytes() >= MailImportMessageLimits.MAX_RAW_SIZE_BYTES) {
            RecordOutcomeResult recorded =
                items.recordOutcomeInNewTransaction(
                    slice,
                    metadata.externalMessageId(),
                    metadataFingerprint(metadata.externalMessageId()),
                    MessageOutcome.MESSAGE_TOO_LARGE,
                    "MESSAGE_TOO_LARGE",
                    null);
            if (recorded == RecordOutcomeResult.STALE_FENCE) return;
            if (recorded.committedRunItem()) budget--;
            continue;
          }
          if (routing
              .resolve(metadata.normalizedDeliveryRecipients())
              .filter(forwardingAddress(slice.alias())::equals)
              .isEmpty()) {
            RecordOutcomeResult recorded =
                items.recordOutcomeInNewTransaction(
                    slice,
                    metadata.externalMessageId(),
                    metadataFingerprint(metadata.externalMessageId()),
                    MessageOutcome.ROUTING_FAILED,
                    "ROUTING_FAILED",
                    null);
            if (recorded == RecordOutcomeResult.STALE_FENCE) return;
            if (recorded.committedRunItem()) budget--;
            continue;
          }
          eligible.add(metadata.externalMessageId());
        }
        if (budget == 0) {
          finish(slice, null, RunStatus.PARTIAL);
          return;
        }
        if (eligible.isEmpty()) continue;
        if (!renewIfNeeded(slice)) return;
        if (expired(slice)) {
          finishPartialPage(slice);
          return;
        }
        List<String> rawEligible = eligible.subList(0, Math.min(eligible.size(), budget));
        for (ExternalEmailFetchResult fetched :
            inbox.getRawMessageBatch(rawEligible, control(slice))) {
          if (!renewIfNeeded(slice)) return;
          if (expired(slice)) {
            finishAtBoundary(slice);
            return;
          }
          if (budget <= 0) {
            finish(slice, null, RunStatus.PARTIAL);
            return;
          }
          if (fetched instanceof OversizedExternalEmail oversized) {
            RecordOutcomeResult recorded =
                items.recordOutcomeInNewTransaction(
                    slice,
                    oversized.externalMessageId(),
                    metadataFingerprint(oversized.externalMessageId()),
                    MessageOutcome.MESSAGE_TOO_LARGE,
                    "MESSAGE_TOO_LARGE",
                    null);
            if (recorded == RecordOutcomeResult.STALE_FENCE) return;
            if (recorded.committedRunItem()) budget--;
            continue;
          }
          ExternalEmail email = (ExternalEmail) fetched;
          ProviderProcessingResult result = process(email);
          RecordOutcomeResult recorded =
              items.recordOutcomeInNewTransaction(
                  slice,
                  email.externalMessageId(),
                  email.sourceMessageFingerprint(),
                  outcome(result),
                  failure(result),
                  result instanceof Parsed parsed ? parsed : null);
          if (recorded == RecordOutcomeResult.STALE_FENCE) return;
          if (recorded.committedRunItem()) budget--;
          if (recorded == RecordOutcomeResult.CREATED
              && result instanceof Parsed
              && connections != null) connections.activateIfSetupReady(slice.connectionId());
          messages.increment();
        }
        if (budget == 0 || rawEligible.size() < eligible.size()) {
          finish(slice, null, RunStatus.PARTIAL);
          return;
        }
      }
      finish(slice, page.nextPageToken(), RunStatus.SUCCEEDED);
    } catch (EmailInboxUnavailableException transientFailure) {
      retry(slice, FailureClass.GMAIL_TRANSIENT);
    } catch (EmailInboxPermanentException permanentFailure) {
      retry(slice, FailureClass.GMAIL_PERMANENT);
    } catch (EmailSliceExpiredException expiredSlice) {
      finish(slice, null, RunStatus.PARTIAL);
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
    int attempt = Math.min(3, slice.attemptCount() + 1);
    long delay = Math.min(30L, 1L << Math.max(0, attempt - 1));
    runs.failRetryablyAndReleaseLeaseInNewTransaction(
        slice,
        attempt,
        now().plusSeconds(delay).plusNanos(random.nextInt(1000) * 1_000_000L),
        failure);
  }

  private void finish(ClaimedRunSlice slice, String token, RunStatus status) {
    runs.completeAndAppendContinuationInNewTransaction(slice, token, status, now());
  }

  /**
   * Requeues the current Gmail page after a slice limit; its next token is unsafe until complete.
   */
  private void finishPartialPage(ClaimedRunSlice slice) {
    finish(
        slice,
        !now().isBefore(slice.runDeadline()) ? null : slice.nextPageToken(),
        RunStatus.PARTIAL);
  }

  /** Finalizes deadline exhaustion without a continuation, while retaining slice continuation. */
  private void finishAtBoundary(ClaimedRunSlice slice) {
    if (!now().isBefore(slice.runDeadline())) finish(slice, null, RunStatus.PARTIAL);
    else finishPartialPage(slice);
  }

  private boolean expired(ClaimedRunSlice slice) {
    return !now().isBefore(slice.sliceDeadline()) || !now().isBefore(slice.runDeadline());
  }

  /** Renews before 45 seconds so a network-bound worker never writes after a lease takeover. */
  private boolean renewIfNeeded(ClaimedRunSlice slice) {
    if (now().isBefore(slice.startedAt().plusSeconds(45))) return true;
    return runs.renewLeaseInNewTransaction(slice, now(), now().plusSeconds(75));
  }

  private EmailRequestControl control(ClaimedRunSlice slice) {
    return new EmailRequestControl(
        slice.sliceDeadline(), () -> !expired(slice) && renewIfNeeded(slice));
  }

  private OffsetDateTime now() {
    return OffsetDateTime.now(clock);
  }

  /** Derives the actual Gmail-deliverable address from the durable opaque import identifier. */
  private String forwardingAddress(String importId) {
    String mailbox = properties.getMailboxAddress().trim();
    if (mailbox.isEmpty() && importId.contains("@")) return importId;
    int at = mailbox.lastIndexOf('@');
    if (at <= 0 || at == mailbox.length() - 1)
      throw new IllegalStateException("Mail Import is enabled but its mailbox address is invalid");
    return mailbox.substring(0, at) + "+" + importId + mailbox.substring(at);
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

  /** Produces a deterministic non-content audit key for messages rejected before raw download. */
  private static String metadataFingerprint(String externalMessageId) {
    try {
      return java.util.HexFormat.of()
          .formatHex(
              MessageDigest.getInstance("SHA-256")
                  .digest(
                      ("mail-import-metadata:" + externalMessageId)
                          .getBytes(StandardCharsets.UTF_8)));
    } catch (java.security.NoSuchAlgorithmException exception) {
      throw new IllegalStateException(exception);
    }
  }
}
