package kakeibo.contexts.imports.mail.infrastructure.gmail;

import com.google.api.client.googleapis.json.GoogleJsonResponseException;
import com.google.api.services.gmail.Gmail;
import com.google.api.services.gmail.model.Message;
import com.google.api.services.gmail.model.MessagePart;
import com.google.api.services.gmail.model.MessagePartHeader;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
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
import kakeibo.contexts.imports.mail.application.port.HeaderAuthenticationEvidence;
import kakeibo.contexts.imports.mail.application.port.MailImportMessageLimits;
import kakeibo.contexts.imports.mail.application.port.OversizedExternalEmail;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/** Bounded Gmail implementation that exposes only Mail Import application values. */
@Component
public class GmailInboxAdapter implements EmailInboxPort {

    private static final Logger log = LoggerFactory.getLogger(GmailInboxAdapter.class);
    static final int MAX_LIST_SIZE = 100;
    static final int MAX_RAW_BATCH_SIZE = 50;
    static final long MAX_RAW_SIZE_BYTES = MailImportMessageLimits.MAX_RAW_SIZE_BYTES;
    private static final Set<String> TRANSIENT_CLIENT_ERROR_REASONS =
            Set.of("rateLimitExceeded", "userRateLimitExceeded", "quotaExceeded", "backendError");
    private static final Pattern EMAIL =
            Pattern.compile("[A-Z0-9._%+-]+@[A-Z0-9.-]+", Pattern.CASE_INSENSITIVE);
    private static final Set<String> TRUSTED_AUTHSERV_IDS = Set.of("mx.google.com");
    private static final Pattern DKIM =
            Pattern.compile(
                    "(?:^|;)\\s*dkim=(pass|fail)\\b(?:(?!;).)*?\\bheader\\.[di]=@?([^\\s;]+)",
                    Pattern.CASE_INSENSITIVE);
    private static final Pattern DMARC =
            Pattern.compile(
                    "(?:^|;)\\s*dmarc=(pass|fail)\\b(?:(?!;).)*?\\bheader\\.from=@?([^\\s;]+)",
                    Pattern.CASE_INSENSITIVE);
    private static final Pattern RETRY_AFTER_TIMESTAMP =
            Pattern.compile(
                    "\\bretry\\s+after\\s+(\\d{4}-\\d{2}-\\d{2}T[0-9:.+-]+Z?)\\b", Pattern.CASE_INSENSITIVE);
    private final Gmail gmail;
    private final GmailMimeDecoder decoder;
    private final MeterRegistry meters;
    private final GmailRequestBudget requestBudget;
    private final Clock clock;
    private final Map<String, ExternalEmailMetadata> metadataById = new ConcurrentHashMap<>();
    private final Map<String, EmailSearchRequest> searchById = new ConcurrentHashMap<>();

    /** Creates an adapter around the preconfigured, readonly Gmail client. */
    public GmailInboxAdapter(Gmail gmail, GmailMimeDecoder decoder, MeterRegistry meters) {
        this(gmail, decoder, meters, new GmailRequestBudget(Clock.systemUTC()), Clock.systemUTC());
    }

    /** Creates an adapter sharing the request budget installed on the Gmail HTTP client. */
    @Autowired
    public GmailInboxAdapter(
            Gmail gmail,
            GmailMimeDecoder decoder,
            MeterRegistry meters,
            GmailRequestBudget requestBudget) {
        this(gmail, decoder, meters, requestBudget, Clock.systemUTC());
    }

    /** Package-private constructor for full dependency injection and test determinism. */
    GmailInboxAdapter(
            Gmail gmail,
            GmailMimeDecoder decoder,
            MeterRegistry meters,
            GmailRequestBudget requestBudget,
            Clock clock) {
        this.gmail = gmail;
        this.decoder = decoder;
        this.meters = meters;
        this.requestBudget = requestBudget;
        this.clock = clock;
    }

    /** {@inheritDoc} */
    @Override
    public EmailPage search(EmailSearchRequest request) {
        return search(request, unboundedControl());
    }

    /** {@inheritDoc} */
    @Override
    public EmailPage search(EmailSearchRequest request, EmailRequestControl control) {
        requireAuthority(control);
        return timed(
                "list",
                () -> {
                    String query =
                            "deliveredto:"
                                    + request.deliveredTo()
                                    + " after:"
                                    + request.window().receivedAfter().toEpochSecond()
                                    + " before:"
                                    + request.window().receivedBefore().toEpochSecond();
                    log.debug("Executing Gmail messages list search query='{}'", query);
                    var list =
                            gmail.users().messages().list("me").setQ(query).setMaxResults((long) MAX_LIST_SIZE);
                    if (request.pageToken() != null) list.setPageToken(request.pageToken());
                    var response =
                            requestBudget.call(
                                    control.deadline(), GmailRequestBudget.LIST_QUOTA_UNITS, list::execute);
                    List<String> ids =
                            response.getMessages() == null
                                    ? List.of()
                                    : response.getMessages().stream()
                                            .map(Message::getId)
                                            .filter(java.util.Objects::nonNull)
                                            .limit(MAX_LIST_SIZE)
                                            .toList();
                    ids.forEach(id -> searchById.put(id, request));
                    return new EmailPage(ids, response.getNextPageToken());
                });
    }

    /** {@inheritDoc} */
    @Override
    public List<ExternalEmailMetadata> getMetadataBatch(List<String> externalMessageIds) {
        return getMetadataBatch(externalMessageIds, unboundedControl());
    }

    /** {@inheritDoc} */
    @Override
    public List<ExternalEmailMetadata> getMetadataBatch(
            List<String> externalMessageIds, EmailRequestControl control) {
        log.debug("Executing getMetadataBatch for {} external message IDs", externalMessageIds.size());
        List<ExternalEmailMetadata> result = new ArrayList<>();
        try {
            for (List<String> batch : batches(externalMessageIds, MAX_RAW_BATCH_SIZE)) {
                if (batch.isEmpty()) continue;
                if (batch.size() == 1) {
                    String id = batch.getFirst();
                    requireAuthority(control);
                    ExternalEmailMetadata metadata = fetchMetadata(id, control);
                    metadataById.put(id, metadata);
                    result.add(metadata);
                    continue;
                }
                // Step 1: Pre-allocate quota reservation slots in deterministic batch order, stopping
                // dispatch if remaining slice window cannot accommodate later items
                try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
                    List<Future<ExternalEmailMetadata>> futures = new ArrayList<>();
                    boolean sliceExpired = false;
                    for (String id : batch) {
                        requireAuthority(control);
                        GmailRequestBudget.QuotaReservation reservation;
                        try {
                            reservation =
                                    requestBudget.reserve(
                                            GmailRequestBudget.METADATA_QUOTA_UNITS, control.deadline());
                        } catch (EmailSliceExpiredException expired) {
                            log.debug(
                                    "Slice deadline reached reserving quota for metadata message id={}; stopping batch dispatch",
                                    id);
                            sliceExpired = true;
                            break;
                        }
                        futures.add(
                                executor.submit(
                                        () -> {
                                            ExternalEmailMetadata metadata = fetchMetadata(id, reservation, control);
                                            metadataById.put(id, metadata);
                                            return metadata;
                                        }));
                    }
                    // Step 2: Await completion and collect results in deterministic batch order
                    for (Future<ExternalEmailMetadata> future : futures) {
                        result.add(unwrapFuture(future));
                    }
                    if (sliceExpired) {
                        break;
                    }
                }
            }
        } catch (EmailSliceExpiredException expired) {
            if (result.isEmpty()) throw expired;
            log.debug(
                    "Slice deadline reached during metadata batch; returning {} completed results",
                    result.size());
        }
        if (result.isEmpty() && !externalMessageIds.isEmpty()) {
            throw new EmailSliceExpiredException();
        }
        return List.copyOf(result);
    }

    /** {@inheritDoc} */
    @Override
    public List<ExternalEmailFetchResult> getRawMessageBatch(List<String> externalMessageIds) {
        return getRawMessageBatch(externalMessageIds, unboundedControl());
    }

    /** {@inheritDoc} */
    @Override
    public List<ExternalEmailFetchResult> getRawMessageBatch(
            List<String> externalMessageIds, EmailRequestControl control) {
        log.debug(
                "Executing getRawMessageBatch for {} external message IDs", externalMessageIds.size());
        List<ExternalEmailFetchResult> result = new ArrayList<>();
        boolean sliceExpiredOverall = false;
        try {
            for (List<String> batch : batches(externalMessageIds, MAX_RAW_BATCH_SIZE)) {
                List<String> eligibleIds = new ArrayList<>();
                for (String id : batch) {
                    ExternalEmailMetadata inspected = metadataById.get(id);
                    if (inspected == null
                            || inspected.rawSizeBytes() >= MailImportMessageLimits.MAX_RAW_SIZE_BYTES
                            || !eligible(id, inspected)) continue;
                    eligibleIds.add(id);
                }
                if (eligibleIds.isEmpty()) continue;
                if (eligibleIds.size() == 1) {
                    String id = eligibleIds.getFirst();
                    requireAuthority(control);
                    result.add(fetchRawMessage(id, metadataById.get(id), control));
                    continue;
                }
                // Step 1: Pre-allocate quota reservation slots in deterministic order for eligible messages
                try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
                    List<Future<ExternalEmailFetchResult>> futures = new ArrayList<>();
                    boolean sliceExpired = false;
                    for (String id : eligibleIds) {
                        requireAuthority(control);
                        GmailRequestBudget.QuotaReservation reservation;
                        try {
                            reservation =
                                    requestBudget.reserve(GmailRequestBudget.RAW_QUOTA_UNITS, control.deadline());
                        } catch (EmailSliceExpiredException expired) {
                            log.debug(
                                    "Slice deadline reached reserving quota for raw message id={}; stopping batch dispatch",
                                    id);
                            sliceExpired = true;
                            sliceExpiredOverall = true;
                            break;
                        }
                        ExternalEmailMetadata inspected = metadataById.get(id);
                        futures.add(
                                executor.submit(() -> fetchRawMessage(id, inspected, reservation, control)));
                    }
                    // Step 2: Await completion and collect results in deterministic order
                    for (Future<ExternalEmailFetchResult> future : futures) {
                        result.add(unwrapFuture(future));
                    }
                    if (sliceExpired) {
                        break;
                    }
                }
            }
        } catch (EmailSliceExpiredException expired) {
            if (result.isEmpty()) throw expired;
            log.debug(
                    "Slice deadline reached during raw message batch; returning {} completed results",
                    result.size());
        }
        if (sliceExpiredOverall && result.isEmpty()) {
            throw new EmailSliceExpiredException();
        }
        return List.copyOf(result);
    }

    /**
     * Fetches metadata for one message under thread-confined slice deadline and metrics tracking.
     *
     * @param id external Gmail message identifier
     * @param control slice deadline and authority control
     * @return inspected metadata containing header authentication and recipient values
     */
    private ExternalEmailMetadata fetchMetadata(String id, EmailRequestControl control) {
        return timed(
                "metadata",
                GmailRequestBudget.METADATA_QUOTA_UNITS,
                () -> {
                    Message message =
                            gmail
                                    .users()
                                    .messages()
                                    .get("me", id)
                                    .setFormat("metadata")
                                    .setMetadataHeaders(List.of("Delivered-To", "Authentication-Results", "From"))
                                    .execute();
                    return metadata(message);
                },
                control);
    }

    /**
     * Fetches metadata for one message using an existing, pre-allocated quota reservation.
     *
     * <p>Callers must own and supply a valid {@link GmailRequestBudget.QuotaReservation} obtained in
     * FIFO batch order to avoid redundant quota acquisition. The executing thread awaits its
     * scheduled quota slot via {@code reservation.awaitSlot()}, failing fast with {@link
     * EmailSliceExpiredException} if interrupted or if the slice deadline expires before the network
     * request completes.
     *
     * @param id external Gmail message identifier
     * @param reservation pre-allocated quota reservation handle pacing this request
     * @param control slice deadline and authority control
     * @return inspected metadata containing header authentication and recipient values
     */
    private ExternalEmailMetadata fetchMetadata(
            String id, GmailRequestBudget.QuotaReservation reservation, EmailRequestControl control) {
        return timed(
                "metadata",
                reservation,
                () -> {
                    Message message =
                            gmail
                                    .users()
                                    .messages()
                                    .get("me", id)
                                    .setFormat("metadata")
                                    .setMetadataHeaders(List.of("Delivered-To", "Authentication-Results", "From"))
                                    .execute();
                    return metadata(message);
                },
                control);
    }

    /**
     * Downloads raw RFC 822 payload, enforces size limits, and decodes sanitized text content.
     *
     * @param id external Gmail message identifier
     * @param inspected pre-filtered metadata for recipient and authentication evidence
     * @param control slice deadline and authority control
     * @return decoded external email or oversized rejection result
     */
    private ExternalEmailFetchResult fetchRawMessage(
            String id, ExternalEmailMetadata inspected, EmailRequestControl control) {
        return timed(
                "raw",
                GmailRequestBudget.RAW_QUOTA_UNITS,
                () -> {
                    Message message = gmail.users().messages().get("me", id).setFormat("raw").execute();
                    if (estimatedRawBytes(message.getRaw()) >= MailImportMessageLimits.MAX_RAW_SIZE_BYTES)
                        return new OversizedExternalEmail(id);
                    GmailMimeDecoder.DecodedMail text = decoder.decode(message);
                    return new ExternalEmail(
                            id,
                            internalDate(message),
                            inspected.normalizedDeliveryRecipients(),
                            inspected.authenticationEvidence(),
                            fingerprint(message.getRaw()),
                            text.subject(),
                            text.plainText(),
                            text.sanitizedHtmlText());
                },
                control);
    }

    /**
     * Downloads raw RFC 822 payload using an existing, pre-allocated quota reservation, enforces size
     * limits, and decodes sanitized text content.
     *
     * <p>The caller must supply a pre-allocated {@link GmailRequestBudget.QuotaReservation} to
     * maintain deterministic FIFO token pacing across concurrent worker threads without double
     * reserving. Awaits the assigned slot and executes under thread-confined slice deadline bounds;
     * throws {@link EmailSliceExpiredException} if the slice deadline expires while awaiting the slot
     * or executing the request.
     *
     * @param id external Gmail message identifier
     * @param inspected pre-filtered metadata for recipient and authentication evidence
     * @param reservation pre-allocated quota reservation handle pacing this request
     * @param control slice deadline and authority control
     * @return decoded external email or oversized rejection result
     */
    private ExternalEmailFetchResult fetchRawMessage(
            String id,
            ExternalEmailMetadata inspected,
            GmailRequestBudget.QuotaReservation reservation,
            EmailRequestControl control) {
        return timed(
                "raw",
                reservation,
                () -> {
                    Message message = gmail.users().messages().get("me", id).setFormat("raw").execute();
                    if (estimatedRawBytes(message.getRaw()) >= MailImportMessageLimits.MAX_RAW_SIZE_BYTES)
                        return new OversizedExternalEmail(id);
                    GmailMimeDecoder.DecodedMail text = decoder.decode(message);
                    return new ExternalEmail(
                            id,
                            internalDate(message),
                            inspected.normalizedDeliveryRecipients(),
                            inspected.authenticationEvidence(),
                            fingerprint(message.getRaw()),
                            text.subject(),
                            text.plainText(),
                            text.sanitizedHtmlText());
                },
                control);
    }

    /**
     * Unwraps a concurrent task future, translating interrupted execution or underlying exceptions.
     */
    private <T> T unwrapFuture(Future<T> future) {
        try {
            return future.get();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new EmailSliceExpiredException();
        } catch (ExecutionException exception) {
            Throwable cause = exception.getCause();
            if (cause instanceof RuntimeException runtime) {
                throw runtime;
            }
            if (cause instanceof Error error) {
                throw error;
            }
            throw new IllegalStateException("Failed to execute concurrent Gmail API call", cause);
        }
    }

    private ExternalEmailMetadata metadata(Message message) {
        MessagePart payload = message.getPayload();
        return new ExternalEmailMetadata(
                message.getId(),
                internalDate(message),
                recipients(headers(payload, "Delivered-To")),
                message.getSizeEstimate() == null ? Long.MAX_VALUE : message.getSizeEstimate(),
                evidence(payload));
    }

    private HeaderAuthenticationEvidence evidence(MessagePart payload) {
        List<MessagePartHeader> headers =
                payload == null || payload.getHeaders() == null ? List.of() : payload.getHeaders();
        List<String> authHeaders = headers(headers, "Authentication-Results");
        List<String> fromHeaders = headers(headers, "From");
        List<String> fromMailboxes = recipients(fromHeaders);
        AuthenticationResult outer =
                authHeaders.isEmpty() ? null : trustedAuthenticationResult(authHeaders.getFirst());
        boolean identityAmbiguous =
                fromHeaders.size() != 1 || fromMailboxes.size() != 1 || outer == null;
        if (outer != null) {
            for (String additional : authHeaders.stream().skip(1).toList()) {
                AuthenticationResult duplicate = trustedAuthenticationResult(additional);
                if (duplicate != null && !outer.equals(duplicate)) identityAmbiguous = true;
            }
        }
        String from = fromMailboxes.size() == 1 ? fromMailboxes.getFirst() : null;
        boolean dmarcAligned =
                outer != null
                        && outer.dmarcPass()
                        && from != null
                        && domainOf(from).equals(outer.dmarcFromDomain());
        return new HeaderAuthenticationEvidence(
                from,
                headers.stream()
                        .map(MessagePartHeader::getName)
                        .filter(java.util.Objects::nonNull)
                        .toList(),
                outer == null ? null : outer.dkimDomain(),
                outer != null && outer.dkimPass(),
                outer != null && outer.dmarcPass(),
                dmarcAligned,
                identityAmbiguous);
    }

    /** Parses one Gmail-authenticated hop only; unrecognized hops cannot supply provider evidence. */
    private AuthenticationResult trustedAuthenticationResult(String value) {
        if (value == null) return null;
        int separator = value.indexOf(';');
        if (separator < 1) return null;
        String authservId = value.substring(0, separator).trim().toLowerCase(Locale.ROOT);
        if (!TRUSTED_AUTHSERV_IDS.contains(authservId)) return null;
        Matcher dkim = DKIM.matcher(value);
        Matcher dmarc = DMARC.matcher(value);
        if (!dkim.find() || !dmarc.find()) return null;
        String dkimStatus = dkim.group(1); // Group 1: DKIM verification result token
        String dkimIdentity = dkim.group(2); // Group 2: DKIM signing domain or email address
        String dmarcStatus = dmarc.group(1); // Group 1: DMARC verification result token
        String dmarcDomain = dmarc.group(2); // Group 2: DMARC aligned header.from domain
        return new AuthenticationResult(
                "pass".equalsIgnoreCase(dkimStatus),
                domainOf(dkimIdentity),
                "pass".equalsIgnoreCase(dmarcStatus),
                domainOf(dmarcDomain));
    }

    private String domainOf(String value) {
        if (value == null) return "";
        int at = value.lastIndexOf('@');
        return (at >= 0 ? value.substring(at + 1) : value).trim().toLowerCase(Locale.ROOT);
    }

    private List<String> headers(MessagePart payload, String name) {
        return payload == null ? List.of() : headers(payload.getHeaders(), name);
    }

    private List<String> headers(List<MessagePartHeader> headers, String name) {
        if (headers == null) return List.of();
        return headers.stream()
                .filter(header -> name.equalsIgnoreCase(header.getName()))
                .map(MessagePartHeader::getValue)
                .filter(java.util.Objects::nonNull)
                .toList();
    }

    private List<String> recipients(Collection<String> values) {
        LinkedHashSet<String> recipients = new LinkedHashSet<>();
        for (String value : values) {
            Matcher matcher = EMAIL.matcher(value);
            while (matcher.find()) recipients.add(matcher.group().toLowerCase(Locale.ROOT));
        }
        return List.copyOf(recipients);
    }

    private OffsetDateTime internalDate(Message message) {
        return message.getInternalDate() == null
                ? null
                : OffsetDateTime.ofInstant(Instant.ofEpochMilli(message.getInternalDate()), ZoneOffset.UTC);
    }

    /**
     * Calculates the decoded byte count before decoding so raw payloads over the adapter cap never
     * reach a materializing decoder.
     */
    private long estimatedRawBytes(String raw) {
        if (raw == null || raw.isEmpty()) return raw == null ? Long.MAX_VALUE : 0;
        int padding = trailingPadding(raw);
        int encodedLength = raw.length() - padding;
        if (padding > 2 || encodedLength == 0 || !hasValidBase64UrlShape(raw, encodedLength, padding))
            return Long.MAX_VALUE;
        long fullGroups = encodedLength / 4;
        return switch (encodedLength % 4) {
            case 0 -> fullGroups * 3;
            case 2 -> fullGroups * 3 + 1;
            case 3 -> fullGroups * 3 + 2;
            default -> Long.MAX_VALUE;
        };
    }

    /** Counts suffix padding, which Base64 encoding never includes in decoded data. */
    private int trailingPadding(String raw) {
        int padding = 0;
        for (int index = raw.length() - 1; index >= 0 && raw.charAt(index) == '='; index--) {
            padding++;
        }
        return padding;
    }

    /** Rejects malformed Base64url before an estimate could accidentally allow an invalid source. */
    private boolean hasValidBase64UrlShape(String raw, int encodedLength, int padding) {
        if (padding > 0
                && (raw.length() % 4 != 0
                        || (padding == 1 && encodedLength % 4 != 3)
                        || (padding == 2 && encodedLength % 4 != 2))) return false;
        for (int index = 0; index < encodedLength; index++) {
            char character = raw.charAt(index);
            if (!(character >= 'A' && character <= 'Z')
                    && !(character >= 'a' && character <= 'z')
                    && !(character >= '0' && character <= '9')
                    && character != '-'
                    && character != '_') return false;
        }
        return true;
    }

    private String fingerprint(String raw) {
        if (raw == null || estimatedRawBytes(raw) >= MailImportMessageLimits.MAX_RAW_SIZE_BYTES)
            return "";
        try {
            byte[] decoded = Base64.getUrlDecoder().decode(raw);
            return java.util.HexFormat.of()
                    .formatHex(MessageDigest.getInstance("SHA-256").digest(decoded));
        } catch (IllegalArgumentException | NoSuchAlgorithmException exception) {
            return "";
        }
    }

    private List<List<String>> batches(List<String> ids, int max) {
        if (ids == null) return List.of();
        List<String> filtered = ids.stream().filter(java.util.Objects::nonNull).toList();
        List<List<String>> batches = new ArrayList<>();
        for (int start = 0; start < filtered.size(); start += max) {
            batches.add(filtered.subList(start, Math.min(start + max, filtered.size())));
        }
        return List.copyOf(batches);
    }

    private <T> T timed(String operation, IoSupplier<T> supplier) {
        Timer.Sample sample = Timer.start(meters);
        long startMs = System.currentTimeMillis();
        try {
            T result = supplier.get();
            long durationMs = System.currentTimeMillis() - startMs;
            request(operation, "success");
            log.debug("Gmail API operation succeeded operation={} durationMs={}", operation, durationMs);
            return result;
        } catch (IOException exception) {
            long durationMs = System.currentTimeMillis() - startMs;
            request(operation, "failure");
            OffsetDateTime retryAfter = null;
            if (exception instanceof GoogleJsonResponseException response) {
                boolean transientError = isTransient(response);
                log.warn(
                        "Gmail API request failed operation={} durationMs={} statusCode={} transient={} exception={}",
                        operation,
                        durationMs,
                        response.getStatusCode(),
                        transientError,
                        exception.getClass().getSimpleName());
                if (!transientError) throw new EmailInboxPermanentException(exception);
                retryAfter = extractRetryAfter(response);
            } else {
                log.warn(
                        "Gmail API transport failure operation={} durationMs={} exception={}",
                        operation,
                        durationMs,
                        exception.getClass().getSimpleName());
            }
            throw new EmailInboxUnavailableException(exception, retryAfter);
        } finally {
            sample.stop(
                    Timer.builder("kakeibo_mail_import_gmail_duration_seconds")
                            .tag("operation", operation)
                            .register(meters));
        }
    }

    /**
     * Extracts a provider-advised retry timestamp from either the HTTP {@code Retry-After} header
     * (delta-seconds or RFC-1123 HTTP-date) or Google's {@code Retry after <ISO-8601>} error message.
     */
    private OffsetDateTime extractRetryAfter(GoogleJsonResponseException response) {
        // Step 1: Inspect HTTP Retry-After header if present
        if (response.getHeaders() != null && response.getHeaders().getRetryAfter() != null) {
            String headerValue = response.getHeaders().getRetryAfter().trim();
            OffsetDateTime parsedHeader = parseRetryAfterHeader(headerValue);
            if (parsedHeader != null) {
                return parsedHeader;
            }
        }

        // Step 2: Inspect Google JSON error message for "Retry after <ISO-8601 timestamp>"
        String errorMessage =
                response.getDetails() != null && response.getDetails().getMessage() != null
                        ? response.getDetails().getMessage()
                        : response.getMessage();
        if (errorMessage != null) {
            Matcher matcher = RETRY_AFTER_TIMESTAMP.matcher(errorMessage);
            if (matcher.find()) {
                final int isoTimestampGroupIndex = 1; // Group 1: ISO-8601 retry timestamp
                String isoTimestamp = matcher.group(isoTimestampGroupIndex);
                try {
                    return OffsetDateTime.parse(isoTimestamp).withOffsetSameInstant(ZoneOffset.UTC);
                } catch (DateTimeParseException ignored) {
                    // Ignore malformed timestamp and fall back to standard exponential backoff
                }
            }
        }
        return null;
    }

    /**
     * Parses the provider's HTTP {@code Retry-After} header into an absolute UTC timestamp.
     *
     * <p>Google HTTP responses may provide a {@code Retry-After} header expressed either as decimal
     * delta-seconds (RFC 9110 § 10.2.3) or as an HTTP-date (RFC 1123). This method maps relative
     * delta-seconds to an absolute timestamp relative to the adapter's reference {@link Clock},
     * normalizes RFC 1123 date strings to {@link ZoneOffset#UTC}, and returns {@code null} if the
     * header is empty, non-positive, or unparseable so callers can distinguish an unusable provider
     * hint from a scheduled retry.
     *
     * @param headerValue raw header value from {@link HttpHeaders#getRetryAfter()}
     * @return normalized UTC retry timestamp, or {@code null} if absent, non-positive, or invalid
     */
    private OffsetDateTime parseRetryAfterHeader(String headerValue) {
        if (headerValue.isEmpty()) {
            return null;
        }
        try {
            long delaySeconds = Long.parseLong(headerValue);
            if (delaySeconds > 0) {
                return OffsetDateTime.now(clock).plusSeconds(delaySeconds);
            }
            return null;
        } catch (NumberFormatException notDeltaSeconds) {
            try {
                return ZonedDateTime.parse(headerValue, DateTimeFormatter.RFC_1123_DATE_TIME)
                        .toOffsetDateTime()
                        .withOffsetSameInstant(ZoneOffset.UTC);
            } catch (DateTimeParseException ignored) {
                return null;
            }
        }
    }

    /**
     * Preserves terminal handling for ordinary client errors while allowing Gmail's explicit quota
     * signals to use the application's bounded retry policy.
     */
    private boolean isTransient(GoogleJsonResponseException response) {
        final int serverErrorStatusThreshold = 500; // HTTP 5xx server error status threshold
        final int tooManyRequestsStatusCode = 429; // HTTP 429 Too Many Requests
        final int clientErrorStatusThreshold = 400; // HTTP 4xx client error status threshold
        if (response.getStatusCode() >= serverErrorStatusThreshold
                || response.getStatusCode() == tooManyRequestsStatusCode) return true;
        return response.getStatusCode() >= clientErrorStatusThreshold
                && response.getDetails() != null
                && response.getDetails().getErrors() != null
                && response.getDetails().getErrors().stream()
                        .map(com.google.api.client.googleapis.json.GoogleJsonError.ErrorInfo::getReason)
                        .anyMatch(TRANSIENT_CLIENT_ERROR_REASONS::contains);
    }

    /**
     * Times a request whose low-level HTTP initialization and quota-unit token bucket reservation use
     * the supplied slice deadline.
     */
    private <T> T timed(
            String operation, int quotaUnits, IoSupplier<T> supplier, EmailRequestControl control) {
        return timed(
                operation, () -> requestBudget.call(control.deadline(), quotaUnits, supplier::get));
    }

    /**
     * Times a request whose low-level HTTP initialization uses the supplied slice deadline and awaits
     * a previously reserved quota slot.
     */
    private <T> T timed(
            String operation,
            GmailRequestBudget.QuotaReservation reservation,
            IoSupplier<T> supplier,
            EmailRequestControl control) {
        return timed(
                operation, () -> requestBudget.call(control.deadline(), reservation, supplier::get));
    }

    /**
     * Ensures the request control still holds slice authority before issuing a Gmail API call.
     *
     * @throws EmailSliceExpiredException when the slice deadline or lease authority has expired
     */
    private void requireAuthority(EmailRequestControl control) {
        if (!control.mayStartRequest()) throw new EmailSliceExpiredException();
    }

    private EmailRequestControl unboundedControl() {
        return new EmailRequestControl(OffsetDateTime.now(clock).plusSeconds(30), () -> true);
    }

    /**
     * Checks whether a fetched message satisfies the recipient and arrival-window constraints of its
     * originating search request; messages without a tracked search request are treated as eligible.
     */
    private boolean eligible(String id, ExternalEmailMetadata metadata) {
        EmailSearchRequest request = searchById.get(id);
        if (request == null) return true;
        return metadata.normalizedDeliveryRecipients().stream()
                        .anyMatch(recipient -> recipient.equalsIgnoreCase(request.deliveredTo()))
                && metadata.internalDate() != null
                && metadata.internalDate().isAfter(request.window().receivedAfter())
                && metadata.internalDate().isBefore(request.window().receivedBefore());
    }

    private void request(String operation, String outcome) {
        Counter.builder("kakeibo_mail_import_gmail_requests_total")
                .tag("operation", operation)
                .tag("outcome", outcome)
                .register(meters)
                .increment();
    }

    @FunctionalInterface
    private interface IoSupplier<T> {
        T get() throws IOException;
    }

    /** Normalized results emitted by one recognized outer Gmail authentication server. */
    private record AuthenticationResult(
            boolean dkimPass, String dkimDomain, boolean dmarcPass, String dmarcFromDomain) {}
}
