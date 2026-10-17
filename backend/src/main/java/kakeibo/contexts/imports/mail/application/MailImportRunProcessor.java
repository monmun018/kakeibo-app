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
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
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
import kakeibo.contexts.imports.mail.application.port.MailImportMessageLimits;
import kakeibo.contexts.imports.mail.application.port.MessageOutcome;
import kakeibo.contexts.imports.mail.application.port.OversizedExternalEmail;
import kakeibo.contexts.imports.mail.application.port.ParseFailed;
import kakeibo.contexts.imports.mail.application.port.Parsed;
import kakeibo.contexts.imports.mail.application.port.ProviderProcessingResult;
import kakeibo.contexts.imports.mail.application.port.RecordOutcomeResult;
import kakeibo.contexts.imports.mail.domain.run.RunStatus;
import kakeibo.platform.config.MailImportProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/** Processes one short, fenced Gmail run slice without retaining a transaction across I/O. */
@Service
public class MailImportRunProcessor {
  private static final Logger log = LoggerFactory.getLogger(MailImportRunProcessor.class);
  private static final int BATCH_SIZE = 50;
  private static final long LEASE_DURATION_SECONDS = 75L;
  private static final long LEASE_RENEWAL_THRESHOLD_SECONDS = 45L;
  private static final int MAX_RETRY_ATTEMPTS = 3;
  private static final long MAX_RETRY_DELAY_SECONDS = 30L;
  private static final int JITTER_MAX_MILLIS = 1000;
  private static final long NANOS_PER_MILLI = 1_000_000L;
  private final MailRunRepository runs;
  private final MailRunItemRepository items;
  private final EmailInboxPort inbox;
  private final MailMessageProcessor messagesProcessor;
  private final MailConnectionRepository connections;
  private final EmailRoutingResolver routing = new EmailRoutingResolver();
  private final Clock clock;
  private final UUID workerId = UUID.randomUUID();
  private final Counter messages;
  private final Random random;
  private final MailImportProperties properties;

  /** Creates a processor with production time and retry defaults for direct callers. */
  public MailImportRunProcessor(
      MailRunRepository runs,
      MailRunItemRepository items,
      EmailInboxPort inbox,
      MailMessageProcessor messagesProcessor,
      MeterRegistry registry) {
    this(
        runs,
        items,
        inbox,
        messagesProcessor,
        null,
        registry,
        Clock.systemUTC(),
        new Random(),
        new MailImportProperties());
  }

  /** Creates the Spring-managed run orchestrator and its independent message stage. */
  @Autowired
  public MailImportRunProcessor(
      MailRunRepository runs,
      MailRunItemRepository items,
      EmailInboxPort inbox,
      MailMessageProcessor messagesProcessor,
      MailConnectionRepository connections,
      MeterRegistry registry,
      MailImportProperties properties) {
    this(
        runs,
        items,
        inbox,
        messagesProcessor,
        connections,
        registry,
        Clock.systemUTC(),
        new Random(),
        properties);
  }

  MailImportRunProcessor(
      MailRunRepository runs,
      MailRunItemRepository items,
      EmailInboxPort inbox,
      MailMessageProcessor messagesProcessor,
      MeterRegistry registry,
      Clock clock) {
    this(
        runs,
        items,
        inbox,
        messagesProcessor,
        null,
        registry,
        clock,
        new Random(),
        new MailImportProperties());
  }

  MailImportRunProcessor(
      MailRunRepository runs,
      MailRunItemRepository items,
      EmailInboxPort inbox,
      MailMessageProcessor messagesProcessor,
      MeterRegistry registry,
      Clock clock,
      Random random) {
    this(
        runs,
        items,
        inbox,
        messagesProcessor,
        null,
        registry,
        clock,
        random,
        new MailImportProperties());
  }

  MailImportRunProcessor(
      MailRunRepository runs,
      MailRunItemRepository items,
      EmailInboxPort inbox,
      MailMessageProcessor messagesProcessor,
      MailConnectionRepository connections,
      MeterRegistry registry,
      Clock clock) {
    this(
        runs,
        items,
        inbox,
        messagesProcessor,
        connections,
        registry,
        clock,
        new Random(),
        new MailImportProperties());
  }

  MailImportRunProcessor(
      MailRunRepository runs,
      MailRunItemRepository items,
      EmailInboxPort inbox,
      MailMessageProcessor messagesProcessor,
      MeterRegistry registry,
      Clock clock,
      MailImportProperties properties) {
    this(runs, items, inbox, messagesProcessor, null, registry, clock, new Random(), properties);
  }

  /** Centralizes deterministic time, jitter and metric dependencies for all construction paths. */
  private MailImportRunProcessor(
      MailRunRepository runs,
      MailRunItemRepository items,
      EmailInboxPort inbox,
      MailMessageProcessor messagesProcessor,
      MailConnectionRepository connections,
      MeterRegistry registry,
      Clock clock,
      Random random,
      MailImportProperties properties) {
    this.runs = runs;
    this.items = items;
    this.inbox = inbox;
    this.messagesProcessor = messagesProcessor;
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
    // Step 1: Claim an active run slice with a bounded lease window
    OffsetDateTime started = now();
    ClaimedRunSlice slice =
        runs.claimSlice(runId, workerId, started, started.plusSeconds(LEASE_DURATION_SECONDS))
            .orElse(null);
    if (slice == null) return;
    AtomicBoolean leaseLost = new AtomicBoolean(false);
    try {
      // Step 2: Enforce message cap and slice/run deadline before initiating network calls
      if (slice.remainingMessageBudget() == 0) {
        finish(slice, null, RunStatus.PARTIAL);
        return;
      }
      if (expired(slice)) {
        finish(slice, null, RunStatus.PARTIAL);
        return;
      }

      // Step 3: Search the current Gmail page and filter out message IDs already recorded in this
      // run
      EmailPage page =
          inbox.search(
              new EmailSearchRequest(
                  forwardingAddress(slice.alias()), slice.window(), slice.nextPageToken()),
              control(slice, leaseLost));
      Set<String> alreadyProcessed =
          slice.processedMessageCount() > 0
              ? items.findProcessedExternalMessageIds(slice.runId(), slice.userId())
              : Set.of();
      List<String> remainingPageIds =
          alreadyProcessed.isEmpty()
              ? page.externalMessageIds()
              : page.externalMessageIds().stream()
                  .filter(id -> !alreadyProcessed.contains(id))
                  .toList();

      // Step 4: Process remaining page message IDs in bounded chunks under lease and slice controls
      int budget = slice.remainingMessageBudget();
      for (List<String> ids : chunks(remainingPageIds)) {
        if (!renewIfNeeded(slice, leaseLost)) return;
        if (expired(slice) || budget <= 0) {
          finishPartialPage(slice);
          return;
        }
        List<String> eligible = new ArrayList<>();
        for (ExternalEmailMetadata metadata :
            inbox.getMetadataBatch(ids, control(slice, leaseLost))) {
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
          if (!routing.matches(
              metadata.normalizedDeliveryRecipients(), forwardingAddress(slice.alias()))) {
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
        if (!renewIfNeeded(slice, leaseLost)) return;
        if (expired(slice)) {
          finishPartialPage(slice);
          return;
        }
        List<String> rawEligible = eligible.subList(0, Math.min(eligible.size(), budget));
        for (ExternalEmailFetchResult fetched :
            inbox.getRawMessageBatch(rawEligible, control(slice, leaseLost))) {
          if (!renewIfNeeded(slice, leaseLost)) return;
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
          ProviderProcessingResult result = messagesProcessor.process(email);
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

      // Step 5: Complete the current page and queue the next Gmail page if one exists
      finish(slice, page.nextPageToken(), RunStatus.SUCCEEDED);
    } catch (EmailInboxUnavailableException transientFailure) {
      retry(slice, FailureClass.GMAIL_TRANSIENT);
    } catch (EmailInboxPermanentException permanentFailure) {
      retry(slice, FailureClass.GMAIL_PERMANENT);
    } catch (EmailSliceExpiredException expiredSlice) {
      if (!leaseLost.get()) finishAtBoundary(slice);
    }
  }

  /** Persists a retryable or terminal failure transition with bounded exponential backoff. */
  private void retry(ClaimedRunSlice slice, FailureClass failure) {
    int attempt = Math.min(MAX_RETRY_ATTEMPTS, slice.attemptCount() + 1);
    long delay = Math.min(MAX_RETRY_DELAY_SECONDS, 1L << Math.max(0, attempt - 1));
    boolean terminal = failure == FailureClass.GMAIL_PERMANENT || attempt >= MAX_RETRY_ATTEMPTS;
    log.warn(
        "Mail import run slice failed runId={} connectionId={} leaseGeneration={} attempt={} failureClass={} terminal={}",
        slice.runId(),
        slice.connectionId(),
        slice.leaseGeneration(),
        attempt,
        failure,
        terminal);
    runs.failRetryablyAndReleaseLeaseInNewTransaction(
        slice,
        attempt,
        now().plusSeconds(delay).plusNanos(random.nextInt(JITTER_MAX_MILLIS) * NANOS_PER_MILLI),
        failure);
  }

  private void finish(ClaimedRunSlice slice, String token, RunStatus status) {
    runs.completeAndAppendContinuationInNewTransaction(slice, token, status, now());
  }

  /**
   * Requeues the current Gmail page after a slice limit; its next token is unsafe until complete.
   */
  private void finishPartialPage(ClaimedRunSlice slice) {
    if (!now().isBefore(slice.runDeadline())) {
      finish(slice, null, RunStatus.PARTIAL);
      return;
    }
    finish(
        slice,
        slice.nextPageToken(),
        slice.nextPageToken() == null ? RunStatus.QUEUED : RunStatus.PARTIAL);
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
  private boolean renewIfNeeded(ClaimedRunSlice slice, AtomicBoolean leaseLost) {
    if (now().isBefore(slice.startedAt().plusSeconds(LEASE_RENEWAL_THRESHOLD_SECONDS))) return true;
    boolean renewed =
        runs.renewLeaseInNewTransaction(slice, now(), now().plusSeconds(LEASE_DURATION_SECONDS));
    if (!renewed) leaseLost.set(true);
    return renewed;
  }

  private EmailRequestControl control(ClaimedRunSlice slice, AtomicBoolean leaseLost) {
    return new EmailRequestControl(
        slice.sliceDeadline(), () -> !expired(slice) && renewIfNeeded(slice, leaseLost));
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
