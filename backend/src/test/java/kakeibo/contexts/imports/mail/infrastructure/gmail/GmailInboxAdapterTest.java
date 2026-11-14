package kakeibo.contexts.imports.mail.infrastructure.gmail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.google.api.client.googleapis.json.GoogleJsonError;
import com.google.api.client.googleapis.json.GoogleJsonResponseException;
import com.google.api.client.http.HttpHeaders;
import com.google.api.client.http.HttpResponseException;
import com.google.api.services.gmail.Gmail;
import com.google.api.services.gmail.model.ListMessagesResponse;
import com.google.api.services.gmail.model.Message;
import com.google.api.services.gmail.model.MessagePart;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import kakeibo.contexts.imports.mail.application.MailConnectionCommandService;
import kakeibo.contexts.imports.mail.application.MailConnectionRepository;
import kakeibo.contexts.imports.mail.application.MailVerificationRepository;
import kakeibo.contexts.imports.mail.application.port.EmailInboxPermanentException;
import kakeibo.contexts.imports.mail.application.port.EmailInboxUnavailableException;
import kakeibo.contexts.imports.mail.application.port.EmailRequestControl;
import kakeibo.contexts.imports.mail.application.port.EmailSearchRequest;
import kakeibo.contexts.imports.mail.application.port.EmailSliceExpiredException;
import kakeibo.contexts.imports.mail.application.port.ExternalEmail;
import kakeibo.contexts.imports.mail.application.port.ExternalEmailFetchResult;
import kakeibo.contexts.imports.mail.application.port.ExternalEmailMetadata;
import kakeibo.contexts.imports.mail.application.port.HeaderAuthenticationEvidence;
import kakeibo.contexts.imports.mail.application.port.OversizedExternalEmail;
import kakeibo.contexts.imports.mail.application.port.Parsed;
import kakeibo.contexts.imports.mail.domain.connection.ConnectionStatus;
import kakeibo.contexts.imports.mail.domain.run.ImportWindow;
import kakeibo.contexts.imports.mail.infrastructure.provider.mercari.MercariAuthenticityPolicy;
import kakeibo.contexts.imports.mail.infrastructure.provider.mercari.MercariProviderAdapter;
import kakeibo.platform.config.MailImportProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;

class GmailInboxAdapterTest {

    private final Gmail gmail = mock(Gmail.class);
    private final Gmail.Users users = mock(Gmail.Users.class);
    private final Gmail.Users.Messages messages = mock(Gmail.Users.Messages.class);
    private GmailInboxAdapter adapter;

    @BeforeEach
    void setUp() throws Exception {
        when(gmail.users()).thenReturn(users);
        when(users.messages()).thenReturn(messages);
        adapter = new GmailInboxAdapter(gmail, new GmailMimeDecoder(), new SimpleMeterRegistry());
    }

    @Test
    void metadataBatchStopsBeforeNextSerializedGetWhenLeaseCallbackFails() throws Exception {
        Gmail.Users.Messages.Get first = metadataGet("first", 100, instantMillis(12));
        when(messages.get("me", "first")).thenReturn(first);
        AtomicInteger authorityChecks = new AtomicInteger();
        EmailRequestControl control =
                new EmailRequestControl(
                        OffsetDateTime.now().plusMinutes(1), () -> authorityChecks.incrementAndGet() == 1);

        assertThatThrownBy(() -> adapter.getMetadataBatch(List.of("first", "second"), control))
                .isInstanceOf(EmailSliceExpiredException.class);

        verify(messages).get("me", "first");
        verify(messages, never()).get("me", "second");
    }

    @Test
    void socketTimeoutAtSliceDeadlinePropagatesAsSliceExpiredWithoutFailureMetric() throws Exception {
        Instant start = Instant.parse("2026-08-01T00:00:00Z");
        AtomicInteger elapsedSeconds = new AtomicInteger();
        Clock clock =
                new Clock() {
                    @Override
                    public java.time.ZoneId getZone() {
                        return ZoneOffset.UTC;
                    }

                    @Override
                    public Clock withZone(java.time.ZoneId zone) {
                        return this;
                    }

                    @Override
                    public Instant instant() {
                        return start.plusSeconds(elapsedSeconds.get());
                    }
                };
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        GmailInboxAdapter timedAdapter =
                new GmailInboxAdapter(
                        gmail, new GmailMimeDecoder(), registry, new GmailRequestBudget(clock));
        Gmail.Users.Messages.Get slowGet = mock(Gmail.Users.Messages.Get.class);
        when(messages.get("me", "slow")).thenReturn(slowGet);
        when(slowGet.setFormat("metadata")).thenReturn(slowGet);
        when(slowGet.setMetadataHeaders(List.of("Delivered-To", "Authentication-Results", "From")))
                .thenReturn(slowGet);
        when(slowGet.execute())
                .thenAnswer(
                        invocation -> {
                            elapsedSeconds.set(60);
                            throw new java.net.SocketTimeoutException("Read timed out");
                        });
        EmailRequestControl control =
                new EmailRequestControl(
                        OffsetDateTime.ofInstant(start.plusSeconds(60), ZoneOffset.UTC), () -> true);

        assertThatThrownBy(() -> timedAdapter.getMetadataBatch(List.of("slow"), control))
                .isInstanceOf(EmailSliceExpiredException.class);
        assertThat(
                        registry
                                .find("kakeibo_mail_import_gmail_requests_total")
                                .tags("operation", "metadata", "outcome", "failure")
                                .counter())
                .isNull();
    }

    @Test
    void permanentGoogleJsonErrorArrivingAtSliceDeadlineStillThrowsPermanentAndRecordsFailure()
            throws Exception {
        Instant start = Instant.parse("2026-08-01T00:00:00Z");
        AtomicInteger elapsedSeconds = new AtomicInteger();
        Clock clock =
                new Clock() {
                    @Override
                    public java.time.ZoneId getZone() {
                        return ZoneOffset.UTC;
                    }

                    @Override
                    public Clock withZone(java.time.ZoneId zone) {
                        return this;
                    }

                    @Override
                    public Instant instant() {
                        return start.plusSeconds(elapsedSeconds.get());
                    }
                };
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        GmailInboxAdapter timedAdapter =
                new GmailInboxAdapter(
                        gmail, new GmailMimeDecoder(), registry, new GmailRequestBudget(clock));
        Gmail.Users.Messages.Get unauthorizedGet = mock(Gmail.Users.Messages.Get.class);
        when(messages.get("me", "unauthorized")).thenReturn(unauthorizedGet);
        when(unauthorizedGet.setFormat("metadata")).thenReturn(unauthorizedGet);
        when(unauthorizedGet.setMetadataHeaders(
                        List.of("Delivered-To", "Authentication-Results", "From")))
                .thenReturn(unauthorizedGet);
        when(unauthorizedGet.execute())
                .thenAnswer(
                        invocation -> {
                            elapsedSeconds.set(60);
                            throw gmailFailure(401, "authError");
                        });
        EmailRequestControl control =
                new EmailRequestControl(
                        OffsetDateTime.ofInstant(start.plusSeconds(60), ZoneOffset.UTC), () -> true);

        assertThatThrownBy(() -> timedAdapter.getMetadataBatch(List.of("unauthorized"), control))
                .isInstanceOf(EmailInboxPermanentException.class);
        assertMeter(registry, "metadata", "failure", 1);
    }

    @Test
    void searchUsesDeliveredToAndEpochSeconds() throws Exception {
        OffsetDateTime after = OffsetDateTime.of(2026, 8, 1, 0, 0, 0, 0, ZoneOffset.UTC);
        OffsetDateTime before = OffsetDateTime.of(2026, 8, 2, 0, 0, 0, 0, ZoneOffset.UTC);
        Gmail.Users.Messages.List list = mock(Gmail.Users.Messages.List.class);
        when(messages.list("me")).thenReturn(list);
        when(list.setQ("deliveredto:import@example.test after:1785542400 before:1785628800"))
                .thenReturn(list);
        when(list.setMaxResults(100L)).thenReturn(list);
        when(list.execute()).thenReturn(new ListMessagesResponse().setMessages(List.of()));

        adapter.search(
                new EmailSearchRequest(
                        "import@example.test", new ImportWindow(after, before), "continuation-token"));

        verify(list).setQ("deliveredto:import@example.test after:1785542400 before:1785628800");
        verify(list).setMaxResults(100L);
        verify(list).setPageToken("continuation-token");
    }

    @Test
    void treatsGmail429AndQuotaRateLimit403ResponsesAsRetryable() throws Exception {
        for (GoogleJsonResponseException exception :
                List.of(
                        gmailFailure(429, "rateLimitExceeded"),
                        gmailFailure(403, "rateLimitExceeded"),
                        gmailFailure(403, "userRateLimitExceeded"),
                        gmailFailure(403, "quotaExceeded"),
                        gmailFailure(403, "backendError"))) {
            Gmail.Users.Messages.List list = mock(Gmail.Users.Messages.List.class);
            when(messages.list("me")).thenReturn(list);
            when(list.setQ(ArgumentMatchers.anyString())).thenReturn(list);
            when(list.setMaxResults(100L)).thenReturn(list);
            when(list.execute()).thenThrow(exception);

            assertThatThrownBy(() -> adapter.search(request()))
                    .isInstanceOf(EmailInboxUnavailableException.class);
        }
    }

    @Test
    void treatsAuthenticationPermissionAndNotFoundResponsesAsPermanent() throws Exception {
        for (GoogleJsonResponseException exception :
                List.of(
                        gmailFailure(401, "authError"),
                        gmailFailure(403, "forbidden"),
                        gmailFailure(404, "notFound"))) {
            Gmail.Users.Messages.List list = mock(Gmail.Users.Messages.List.class);
            when(messages.list("me")).thenReturn(list);
            when(list.setQ(ArgumentMatchers.anyString())).thenReturn(list);
            when(list.setMaxResults(100L)).thenReturn(list);
            when(list.execute()).thenThrow(exception);

            assertThatThrownBy(() -> adapter.search(request()))
                    .isInstanceOf(EmailInboxPermanentException.class);
        }
    }

    @Test
    void rawOnlyGmailMessageUsesRfc822SubjectAndParsesAsMercariCandidate() throws Exception {
        String id = "raw-only";
        String body =
                Files.readString(
                        Path.of("src/test/resources/mail-import/mercari/id-payment.eml"),
                        StandardCharsets.UTF_8);
        Message raw =
                new Message()
                        .setId(id)
                        .setInternalDate(instantMillis(12))
                        .setRaw(
                                Base64.getUrlEncoder()
                                        .withoutPadding()
                                        .encodeToString(
                                                ("From: notice@mercari.jp\r\n"
                                                                + "Subject: =?UTF-8?B?aUTmsbrmuIjjgafjgYrmlK/miZXjgYTjgYzjgYLjgorjgb7jgZfjgZ8=?=\r\n"
                                                                + "Content-Type: text/plain; charset=UTF-8\r\n\r\n"
                                                                + body)
                                                        .getBytes(StandardCharsets.UTF_8)));
        prepareEligibleRaw(id, raw);

        ExternalEmail email = (ExternalEmail) adapter.getRawMessageBatch(List.of(id)).getFirst();

        assertThat(email.subject()).isEqualTo("iD決済でお支払いがありました");
        ExternalEmail trusted =
                new ExternalEmail(
                        email.externalMessageId(),
                        email.internalDate(),
                        email.normalizedDeliveryRecipients(),
                        new HeaderAuthenticationEvidence(
                                "notice@mercari.jp", List.of(), "mercari.jp", true, true, true, false),
                        email.sourceMessageFingerprint(),
                        email.subject(),
                        email.plainText(),
                        email.sanitizedHtmlText());
        assertThat(new MercariProviderAdapter().process(trusted)).isInstanceOf(Parsed.class);
    }

    @Test
    void verificationServiceUsesTheRealAdapterMetadataGateBeforeFetchingRawContent()
            throws Exception {
        String id = "verification";
        Gmail.Users.Messages.List list = mock(Gmail.Users.Messages.List.class);
        Gmail.Users.Messages.Get metadata = mock(Gmail.Users.Messages.Get.class);
        Gmail.Users.Messages.Get raw = mock(Gmail.Users.Messages.Get.class);
        when(messages.list("me")).thenReturn(list);
        when(list.setQ(ArgumentMatchers.anyString())).thenReturn(list);
        when(list.setMaxResults(100L)).thenReturn(list);
        when(list.execute())
                .thenReturn(new ListMessagesResponse().setMessages(List.of(new Message().setId(id))));
        when(messages.get("me", id)).thenReturn(metadata, raw);
        when(metadata.setFormat("metadata")).thenReturn(metadata);
        when(metadata.setMetadataHeaders(List.of("Delivered-To", "Authentication-Results", "From")))
                .thenReturn(metadata);
        when(metadata.execute())
                .thenReturn(
                        new Message()
                                .setId(id)
                                .setInternalDate(instantMillis(12))
                                .setSizeEstimate(100)
                                .setPayload(
                                        new MessagePart()
                                                .setHeaders(
                                                        List.of(
                                                                header(
                                                                        "Delivered-To",
                                                                        "mail-import+ABCDEFGHJKMNPQRSTVWZ@example.invalid"),
                                                                header("From", "forwarding-noreply@google.com"),
                                                                header(
                                                                        "Authentication-Results",
                                                                        "mx.google.com; dkim=pass header.d=google.com; dmarc=pass"
                                                                                + " header.from=google.com")))));
        when(raw.setFormat("raw")).thenReturn(raw);
        when(raw.execute())
                .thenReturn(
                        rawVerificationMessage(
                                "mail-import+ABCDEFGHJKMNPQRSTVWZ@example.invalid",
                                "https://mail.google.com/verification"));
        MailConnectionRepository store = mock(MailConnectionRepository.class);
        MailVerificationRepository verifications = mock(MailVerificationRepository.class);
        UUID userId = UUID.randomUUID();
        MailConnectionRepository.Connection connection =
                new MailConnectionRepository.Connection(
                        UUID.randomUUID(),
                        userId,
                        "ABCDEFGHJKMNPQRSTVWZ",
                        ConnectionStatus.ADDRESS_ISSUED,
                        OffsetDateTime.ofInstant(Instant.EPOCH, ZoneOffset.UTC),
                        null);
        when(store.findCurrent(userId)).thenReturn(java.util.Optional.of(connection));
        when(verifications.recordVerificationIfCurrent(
                        ArgumentMatchers.eq(connection),
                        ArgumentMatchers.eq(id),
                        ArgumentMatchers.any(),
                        ArgumentMatchers.anyString(),
                        ArgumentMatchers.any(),
                        ArgumentMatchers.any()))
                .thenReturn(
                        java.util.Optional.of(
                                new MailVerificationRepository.VerificationSession(
                                        UUID.randomUUID(),
                                        connection.id(),
                                        id,
                                        OffsetDateTime.ofInstant(
                                                Instant.ofEpochMilli(instantMillis(12)), ZoneOffset.UTC),
                                        "fingerprint",
                                        OffsetDateTime.now().plusMinutes(10),
                                        null)));
        MailImportProperties properties = new MailImportProperties();
        properties.setEnabled(true);
        properties.setMailboxAddress("mail-import@example.invalid");
        properties.setOauthClientId("client");
        properties.setOauthClientSecret("secret");
        properties.setOauthRefreshToken("token");
        properties.setVerificationAllowedHosts(List.of("mail.google.com"));

        assertThat(
                        new MailConnectionCommandService(
                                        store,
                                        verifications,
                                        adapter,
                                        uri -> true,
                                        properties,
                                        Clock.fixed(Instant.parse("2026-08-02T00:00:00Z"), ZoneOffset.UTC))
                                .checkVerification(userId)
                                .found())
                .isTrue();

        verify(metadata).setFormat("metadata");
        verify(raw).setFormat("raw");
    }

    @Test
    void rawBatchNeverExceedsFiftyAndOversizedMetadataSkipsRaw() throws Exception {
        Gmail.Users.Messages.Get metadata = mock(Gmail.Users.Messages.Get.class);
        when(messages.get("me", "oversized")).thenReturn(metadata);
        when(metadata.setFormat("metadata")).thenReturn(metadata);
        when(metadata.setMetadataHeaders(List.of("Delivered-To", "Authentication-Results", "From")))
                .thenReturn(metadata);
        when(metadata.execute())
                .thenReturn(
                        new Message()
                                .setId("oversized")
                                .setInternalDate(1_785_542_400_000L)
                                .setSizeEstimate(1_048_577)
                                .setPayload(new MessagePart()));

        adapter.getMetadataBatch(List.of("oversized"));
        List<String> ids =
                java.util.stream.IntStream.range(0, 51).mapToObj(index -> "id-" + index).toList();

        assertThat(adapter.getRawMessageBatch(ids)).isEmpty();
        verify(metadata).setFormat("metadata");
    }

    @Test
    void rawBatchMaterializesAtMostFiftyEligibleMessages() throws Exception {
        Gmail.Users.Messages.Get metadataGet = mock(Gmail.Users.Messages.Get.class);
        Gmail.Users.Messages.Get rawGet = mock(Gmail.Users.Messages.Get.class);
        AtomicInteger gets = new AtomicInteger();
        when(messages.get(ArgumentMatchers.eq("me"), ArgumentMatchers.anyString()))
                .thenAnswer(invocation -> gets.getAndIncrement() < 51 ? metadataGet : rawGet);
        when(metadataGet.setFormat("metadata")).thenReturn(metadataGet);
        when(metadataGet.setMetadataHeaders(ArgumentMatchers.anyList())).thenReturn(metadataGet);
        when(rawGet.setFormat("raw")).thenReturn(rawGet);
        Message metadata = new Message().setSizeEstimate(256).setInternalDate(1_785_542_400_000L);
        Message raw =
                new Message()
                        .setRaw(
                                Base64.getUrlEncoder()
                                        .withoutPadding()
                                        .encodeToString("Content-Type: text/plain\\r\\n\\r\\nsynthetic".getBytes()));
        when(metadataGet.execute()).thenReturn(metadata);
        when(rawGet.execute()).thenReturn(raw);
        List<String> ids =
                java.util.stream.IntStream.range(0, 51).mapToObj(index -> "id-" + index).toList();

        adapter.getMetadataBatch(ids);

        assertThat(adapter.getRawMessageBatch(ids)).hasSize(51);
        verify(messages, times(102)).get(ArgumentMatchers.eq("me"), ArgumentMatchers.anyString());
        for (String id : ids) verify(messages, times(2)).get("me", id);
    }

    @Test
    void metadataOverOneMiBForSameSearchedIdNeverRequestsRaw() throws Exception {
        String id = "requested-oversized";
        prepareSearch(id, request());
        Gmail.Users.Messages.Get metadata = metadataGet(id, 1_048_577, instantMillis(12));

        adapter.getMetadataBatch(List.of(id));

        assertThat(adapter.getRawMessageBatch(List.of(id))).isEmpty();
        verify(messages).get("me", id);
        verify(messages, never()).get("me", id + "-raw");
        verify(metadata, never()).setFormat("raw");
    }

    @Test
    void metadataAtExactlyOneMiBNeverRequestsRaw() throws Exception {
        String id = "exactly-one-mib";
        prepareSearch(id, request());
        Gmail.Users.Messages.Get metadata = metadataGet(id, 1_048_576, instantMillis(12));

        adapter.getMetadataBatch(List.of(id));

        assertThat(adapter.getRawMessageBatch(List.of(id))).isEmpty();
        verify(metadata, never()).setFormat("raw");
    }

    @Test
    void recipientMismatchAndOutOfWindowMetadataNeverRequestRaw() throws Exception {
        String mismatch = "recipient-mismatch";
        String before = "before-window";
        String after = "after-window";
        EmailSearchRequest request = request();
        prepareSearch(mismatch, request);
        prepareSearch(before, request);
        prepareSearch(after, request);
        metadataGet(mismatch, 100, instantMillis(12), "other@example.test");
        metadataGet(before, 100, instantMillis(9), "import@example.test");
        metadataGet(after, 100, instantMillis(21), "import@example.test");

        adapter.getMetadataBatch(List.of(mismatch, before, after));

        assertThat(adapter.getRawMessageBatch(List.of(mismatch, before, after))).isEmpty();
        verify(messages, times(1)).get("me", mismatch);
        verify(messages, times(1)).get("me", before);
        verify(messages, times(1)).get("me", after);
    }

    @Test
    void recordsExactListMetadataAndRawMetersForSuccessAndFailure() throws Exception {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        GmailInboxAdapter measured = new GmailInboxAdapter(gmail, new GmailMimeDecoder(), registry);
        String id = "metered";
        prepareSearch(id, request());
        Gmail.Users.Messages.Get metadata = metadataGet(id, 100, instantMillis(12));
        Gmail.Users.Messages.Get raw = mock(Gmail.Users.Messages.Get.class);
        when(messages.get("me", id)).thenReturn(metadata, raw, metadata, raw);
        when(raw.setFormat("raw")).thenReturn(raw);
        when(raw.execute()).thenReturn(rawMessage("body"));

        measured.search(request());
        measured.getMetadataBatch(List.of(id));
        measured.getRawMessageBatch(List.of(id));
        assertMeter(registry, "list", "success", 1);
        assertMeter(registry, "metadata", "success", 1);
        assertMeter(registry, "raw", "success", 1);

        when(messages.list("me")).thenThrow(new IOException("transport"));
        assertThatThrownBy(() -> measured.search(request()))
                .isInstanceOf(EmailInboxUnavailableException.class);
        when(messages.get("me", "metadata-failure")).thenThrow(new IOException("transport"));
        assertThatThrownBy(() -> measured.getMetadataBatch(List.of("metadata-failure")))
                .isInstanceOf(EmailInboxUnavailableException.class);
        measured.getMetadataBatch(List.of(id));
        when(raw.execute()).thenThrow(new IOException("transport"));
        assertThatThrownBy(() -> measured.getRawMessageBatch(List.of(id)))
                .isInstanceOf(EmailInboxUnavailableException.class);
        assertMeter(registry, "list", "failure", 1);
        assertMeter(registry, "metadata", "failure", 1);
        assertMeter(registry, "raw", "failure", 1);
        assertThat(
                        registry
                                .get("kakeibo_mail_import_gmail_duration_seconds")
                                .tag("operation", "list")
                                .timer()
                                .count())
                .isEqualTo(2);
        assertThat(
                        registry
                                .get("kakeibo_mail_import_gmail_duration_seconds")
                                .tag("operation", "metadata")
                                .timer()
                                .count())
                .isEqualTo(3);
        assertThat(
                        registry
                                .get("kakeibo_mail_import_gmail_duration_seconds")
                                .tag("operation", "raw")
                                .timer()
                                .count())
                .isEqualTo(2);
    }

    @Test
    void reportsPaddedRawPayloadAtExactlyOneMiBAsOversizedWithoutDecoding() throws Exception {
        String id = "padded-exact";
        prepareEligibleRaw(id, rawMessageOfExactBytes(GmailInboxAdapter.MAX_RAW_SIZE_BYTES, true));

        assertThat(adapter.getRawMessageBatch(List.of(id)))
                .containsExactly(new OversizedExternalEmail(id));
    }

    @Test
    void reportsPaddedRawPayloadOneByteOverOneMiBBeforeDecoding() throws Exception {
        String id = "padded-over";
        prepareEligibleRaw(id, rawMessageOfExactBytes(GmailInboxAdapter.MAX_RAW_SIZE_BYTES + 1, true));

        assertThat(adapter.getRawMessageBatch(List.of(id)))
                .containsExactly(new OversizedExternalEmail(id));
    }

    @Test
    void reportsUnpaddedRawPayloadAtExactlyOneMiBAsOversizedWithoutDecoding() throws Exception {
        String id = "unpadded-exact";
        prepareEligibleRaw(id, rawMessageOfExactBytes(GmailInboxAdapter.MAX_RAW_SIZE_BYTES, false));

        assertThat(adapter.getRawMessageBatch(List.of(id)))
                .containsExactly(new OversizedExternalEmail(id));
    }

    @Test
    void reportsUnpaddedRawPayloadOneByteOverOneMiBBeforeDecoding() throws Exception {
        String id = "unpadded-over";
        prepareEligibleRaw(id, rawMessageOfExactBytes(GmailInboxAdapter.MAX_RAW_SIZE_BYTES + 1, false));

        assertThat(adapter.getRawMessageBatch(List.of(id)))
                .containsExactly(new OversizedExternalEmail(id));
    }

    @Test
    void outerGmailFailureCannotBeOverriddenByAnInjectedInnerPass() throws Exception {
        HeaderAuthenticationEvidence evidence =
                evidence(
                        "outer-failure",
                        List.of(
                                header("From", "notice@mercari.jp"),
                                header(
                                        "Authentication-Results",
                                        "mx.google.com; dkim=fail header.d=mercari.jp; dmarc=fail header.from=mercari.jp"),
                                header(
                                        "Authentication-Results",
                                        "injected.example; dkim=pass header.d=mercari.jp; dmarc=pass header.from=mercari.jp")));

        assertThat(evidence.outerDkimPass()).isFalse();
        assertThat(evidence.dmarcPass()).isFalse();
        assertThat(new MercariAuthenticityPolicy().isTrusted(email(evidence))).isFalse();
    }

    @Test
    void derivesDmarcAlignmentFromTheSameTrustedOuterGmailHop() throws Exception {
        HeaderAuthenticationEvidence aligned =
                evidence(
                        "aligned",
                        List.of(
                                header("From", "notice@mercari.jp"),
                                header(
                                        "Authentication-Results",
                                        "mx.google.com; dkim=pass header.d=mercari.jp; dmarc=pass header.from=mercari.jp")));
        HeaderAuthenticationEvidence mismatch =
                evidence(
                        "mismatch",
                        List.of(
                                header("From", "notice@mercari.jp"),
                                header(
                                        "Authentication-Results",
                                        "mx.google.com; dkim=pass header.d=mercari.jp; dmarc=pass header.from=other.example")));
        HeaderAuthenticationEvidence headerIFormat =
                evidence(
                        "header-i-format",
                        List.of(
                                header("From", "forwarding-noreply@google.com"),
                                header(
                                        "Authentication-Results",
                                        "mx.google.com;\r\n"
                                                + " dkim=pass header.i=@google.com header.s=20251104 header.b=IdNCpOd2;\r\n"
                                                + " spf=pass (google.com: domain of forwarding-noreply@google.com designates 209.85.220.41 as permitted sender) smtp.mailfrom=forwarding-noreply@google.com;\r\n"
                                                + " dmarc=pass (p=REJECT sp=REJECT dis=NONE) header.from=google.com;\r\n"
                                                + " dara=pass header.i=@gmail.com")));

        HeaderAuthenticationEvidence localPartHeaderI =
                evidence(
                        "local-part-header-i",
                        List.of(
                                header("From", "no-reply@mercari.jp"),
                                header(
                                        "Authentication-Results",
                                        "mx.google.com;\r\n"
                                                + " dkim=pass header.i=no-reply@mercari.jp header.s=m001 header.b=LonHTCjH;\r\n"
                                                + " dmarc=pass (p=REJECT sp=REJECT dis=NONE) header.from=mercari.jp")));

        assertThat(new MercariAuthenticityPolicy().isTrusted(email(aligned))).isTrue();
        assertThat(mismatch.dmarcPass()).isTrue();
        assertThat(mismatch.dmarcAligned()).isFalse();
        assertThat(new MercariAuthenticityPolicy().isTrusted(email(mismatch))).isFalse();

        assertThat(headerIFormat.outerDkimPass()).isTrue();
        assertThat(headerIFormat.outerDkimDomain()).isEqualTo("google.com");
        assertThat(headerIFormat.dmarcPass()).isTrue();
        assertThat(headerIFormat.dmarcAligned()).isTrue();
        assertThat(headerIFormat.identityAmbiguous()).isFalse();

        assertThat(localPartHeaderI.outerDkimPass()).isTrue();
        assertThat(localPartHeaderI.outerDkimDomain()).isEqualTo("mercari.jp");
        assertThat(localPartHeaderI.dmarcPass()).isTrue();
        assertThat(localPartHeaderI.dmarcAligned()).isTrue();
        assertThat(new MercariAuthenticityPolicy().isTrusted(email(localPartHeaderI))).isTrue();
    }

    @Test
    void rejectsAmbiguousFromAndUnrecognizedOrConflictingAuthenticationResults() throws Exception {
        HeaderAuthenticationEvidence multipleFrom =
                evidence(
                        "multiple-from",
                        List.of(
                                header("From", "notice@mercari.jp"),
                                header("From", "other@mercari.jp"),
                                header(
                                        "Authentication-Results",
                                        "mx.google.com; dkim=pass header.d=mercari.jp; dmarc=pass header.from=mercari.jp")));
        HeaderAuthenticationEvidence unknownAuthserv =
                evidence(
                        "unknown-authserv",
                        List.of(
                                header("From", "notice@mercari.jp"),
                                header(
                                        "Authentication-Results",
                                        "unknown.example; dkim=pass header.d=mercari.jp; dmarc=pass header.from=mercari.jp")));
        HeaderAuthenticationEvidence conflictingTrustedDuplicate =
                evidence(
                        "conflicting-duplicate",
                        List.of(
                                header("From", "notice@mercari.jp"),
                                header(
                                        "Authentication-Results",
                                        "mx.google.com; dkim=pass header.d=mercari.jp; dmarc=pass header.from=mercari.jp"),
                                header(
                                        "Authentication-Results",
                                        "mx.google.com; dkim=fail header.d=mercari.jp; dmarc=fail header.from=mercari.jp")));

        assertThat(multipleFrom.identityAmbiguous()).isTrue();
        assertThat(unknownAuthserv.identityAmbiguous()).isTrue();
        assertThat(conflictingTrustedDuplicate.identityAmbiguous()).isTrue();
        assertThat(new MercariAuthenticityPolicy().isTrusted(email(multipleFrom))).isFalse();
        assertThat(new MercariAuthenticityPolicy().isTrusted(email(unknownAuthserv))).isFalse();
        assertThat(new MercariAuthenticityPolicy().isTrusted(email(conflictingTrustedDuplicate)))
                .isFalse();
    }

    private void assertMeter(
            SimpleMeterRegistry registry, String operation, String outcome, double count) {
        assertThat(
                        registry
                                .get("kakeibo_mail_import_gmail_requests_total")
                                .tags("operation", operation, "outcome", outcome)
                                .counter()
                                .count())
                .isEqualTo(count);
    }

    private EmailSearchRequest request() {
        return new EmailSearchRequest(
                "import@example.test",
                new ImportWindow(
                        OffsetDateTime.of(2026, 8, 1, 0, 0, 10, 0, ZoneOffset.UTC),
                        OffsetDateTime.of(2026, 8, 1, 0, 0, 20, 0, ZoneOffset.UTC)),
                null);
    }

    private long instantMillis(int second) {
        return OffsetDateTime.of(2026, 8, 1, 0, 0, second, 0, ZoneOffset.UTC)
                .toInstant()
                .toEpochMilli();
    }

    private void prepareSearch(String id, EmailSearchRequest request) throws Exception {
        Gmail.Users.Messages.List list = mock(Gmail.Users.Messages.List.class);
        when(messages.list("me")).thenReturn(list);
        when(list.setQ(ArgumentMatchers.anyString())).thenReturn(list);
        when(list.setMaxResults(100L)).thenReturn(list);
        when(list.execute())
                .thenReturn(new ListMessagesResponse().setMessages(List.of(new Message().setId(id))));
        adapter.search(request);
    }

    private Gmail.Users.Messages.Get metadataGet(String id, int size, long internalDate)
            throws Exception {
        return metadataGet(id, size, internalDate, "import@example.test");
    }

    private Gmail.Users.Messages.Get metadataGet(
            String id, int size, long internalDate, String recipient) throws Exception {
        Gmail.Users.Messages.Get get = mock(Gmail.Users.Messages.Get.class);
        when(messages.get("me", id)).thenReturn(get);
        when(get.setFormat("metadata")).thenReturn(get);
        when(get.setMetadataHeaders(List.of("Delivered-To", "Authentication-Results", "From")))
                .thenReturn(get);
        when(get.execute())
                .thenReturn(
                        new Message()
                                .setId(id)
                                .setInternalDate(internalDate)
                                .setSizeEstimate(size)
                                .setPayload(
                                        new MessagePart()
                                                .setHeaders(
                                                        List.of(
                                                                new com.google.api.services.gmail.model.MessagePartHeader()
                                                                        .setName("Delivered-To")
                                                                        .setValue(recipient)))));
        return get;
    }

    private Message rawMessage(String body) {
        return new Message()
                .setRaw(
                        Base64.getUrlEncoder()
                                .withoutPadding()
                                .encodeToString(("Content-Type: text/plain\r\n\r\n" + body).getBytes()));
    }

    private Message rawVerificationMessage(String address, String link) {
        String content =
                "Delivered-To: "
                        + address
                        + "\r\nFrom: forwarding-noreply@google.com\r\nAuthentication-Results: mx.google.com;"
                        + " dkim=pass header.d=google.com; dmarc=pass header.from=google.com\r\n"
                        + "Content-Type: text/plain\r\n\r\n"
                        + link;
        return new Message()
                .setId("verification")
                .setInternalDate(instantMillis(12))
                .setRaw(
                        Base64.getUrlEncoder()
                                .withoutPadding()
                                .encodeToString(content.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    }

    private void prepareEligibleRaw(String id, Message raw) throws Exception {
        Gmail.Users.Messages.Get metadata = metadataGet(id, 100, instantMillis(12));
        Gmail.Users.Messages.Get rawGet = mock(Gmail.Users.Messages.Get.class);
        when(messages.get("me", id)).thenReturn(metadata, rawGet);
        when(rawGet.setFormat("raw")).thenReturn(rawGet);
        when(rawGet.execute()).thenReturn(raw);
        adapter.getMetadataBatch(List.of(id));
    }

    private Message rawMessageOfExactBytes(long byteCount, boolean padded) {
        String headers = "Content-Type: text/plain; charset=UTF-8\\r\\n\\r\\n";
        String source = headers + "x".repeat(Math.toIntExact(byteCount - headers.length()));
        Base64.Encoder encoder =
                padded ? Base64.getUrlEncoder() : Base64.getUrlEncoder().withoutPadding();
        return new Message().setRaw(encoder.encodeToString(source.getBytes()));
    }

    private HeaderAuthenticationEvidence evidence(
            String id, List<com.google.api.services.gmail.model.MessagePartHeader> headers)
            throws Exception {
        Gmail.Users.Messages.Get get = mock(Gmail.Users.Messages.Get.class);
        when(messages.get("me", id)).thenReturn(get);
        when(get.setFormat("metadata")).thenReturn(get);
        when(get.setMetadataHeaders(List.of("Delivered-To", "Authentication-Results", "From")))
                .thenReturn(get);
        when(get.execute())
                .thenReturn(
                        new Message()
                                .setId(id)
                                .setInternalDate(instantMillis(12))
                                .setSizeEstimate(100)
                                .setPayload(new MessagePart().setHeaders(headers)));
        return adapter.getMetadataBatch(List.of(id)).getFirst().authenticationEvidence();
    }

    private ExternalEmail email(HeaderAuthenticationEvidence evidence) {
        return new ExternalEmail(
                "synthetic-message", null, List.of(), evidence, "synthetic-fingerprint", "", "", null);
    }

    private GoogleJsonResponseException gmailFailure(int status, String reason) {
        GoogleJsonError.ErrorInfo error = new GoogleJsonError.ErrorInfo();
        error.setReason(reason);
        GoogleJsonError details = new GoogleJsonError();
        details.setCode(status);
        details.setErrors(List.of(error));
        return new GoogleJsonResponseException(
                new HttpResponseException.Builder(status, "Gmail failure", new HttpHeaders()), details);
    }

    private com.google.api.services.gmail.model.MessagePartHeader header(String name, String value) {
        return new com.google.api.services.gmail.model.MessagePartHeader()
                .setName(name)
                .setValue(value);
    }

    @Test
    void getMetadataBatchPreservesInputOrderAcrossConcurrentTasks() throws Exception {
        List<String> ids = List.of("msg-1", "msg-2", "msg-3", "msg-4", "msg-5");
        for (String id : ids) {
            metadataGet(id, 200, instantMillis(12));
        }
        List<ExternalEmailMetadata> results = adapter.getMetadataBatch(ids);
        assertThat(results).hasSize(5);
        assertThat(results.stream().map(ExternalEmailMetadata::externalMessageId).toList())
                .containsExactly("msg-1", "msg-2", "msg-3", "msg-4", "msg-5");
    }

    @Test
    void getRawMessageBatchPreservesEligibleOrderAcrossConcurrentTasks() throws Exception {
        List<String> ids = List.of("msg-1", "msg-2", "msg-3");
        for (String id : ids) {
            Gmail.Users.Messages.Get metadata = mock(Gmail.Users.Messages.Get.class);
            Gmail.Users.Messages.Get rawGet = mock(Gmail.Users.Messages.Get.class);
            when(messages.get("me", id)).thenReturn(metadata, rawGet);
            when(metadata.setFormat("metadata")).thenReturn(metadata);
            when(metadata.setMetadataHeaders(List.of("Delivered-To", "Authentication-Results", "From")))
                    .thenReturn(metadata);
            when(metadata.execute())
                    .thenReturn(
                            new Message()
                                    .setId(id)
                                    .setInternalDate(instantMillis(12))
                                    .setSizeEstimate(200)
                                    .setPayload(
                                            new MessagePart()
                                                    .setHeaders(
                                                            List.of(
                                                                    new com.google.api.services.gmail.model.MessagePartHeader()
                                                                            .setName("Delivered-To")
                                                                            .setValue("import@example.test")))));
            when(rawGet.setFormat("raw")).thenReturn(rawGet);
            when(rawGet.execute())
                    .thenReturn(
                            new Message()
                                    .setId(id)
                                    .setInternalDate(instantMillis(12))
                                    .setRaw(
                                            Base64.getUrlEncoder()
                                                    .encodeToString(
                                                            "Subject: Test\r\n\r\nBody".getBytes(StandardCharsets.UTF_8))));
        }
        adapter.getMetadataBatch(ids);

        List<ExternalEmailFetchResult> results = adapter.getRawMessageBatch(ids);
        assertThat(results).hasSize(3);
        assertThat(results.stream().map(r -> ((ExternalEmail) r).externalMessageId()).toList())
                .containsExactly("msg-1", "msg-2", "msg-3");
    }

    @Test
    void quotaUnitBudgetPreservesCompletedBatchResultsWhenLaterItemExceedsRemainingSliceWindow()
            throws Exception {
        Instant start = Instant.parse("2026-08-01T00:00:00Z");
        Clock clock = Clock.fixed(start, ZoneOffset.UTC);
        // 6,000 units/minute => 20 units (metadata) reserves 200ms per message
        GmailRequestBudget budget = new GmailRequestBudget(clock, 6_000, duration -> {});
        GmailInboxAdapter pacedAdapter =
                new GmailInboxAdapter(
                        gmail, new GmailMimeDecoder(), new SimpleMeterRegistry(), budget, clock);

        metadataGet("msg-1", 150, instantMillis(10));
        metadataGet("msg-2", 150, instantMillis(10));

        // Deadline 150ms from start: 1st metadata call (slot at 0ms) succeeds and advances next slot to
        // 200ms; 2nd metadata call sees 200ms >= 150ms deadline and throws EmailSliceExpiredException.
        // Rather than discarding msg-1, getMetadataBatch preserves the completed result.
        EmailRequestControl control =
                new EmailRequestControl(
                        OffsetDateTime.ofInstant(start.plusMillis(150), ZoneOffset.UTC), () -> true);

        List<ExternalEmailMetadata> completed =
                pacedAdapter.getMetadataBatch(List.of("msg-1", "msg-2"), control);
        assertThat(completed).hasSize(1);
        assertThat(completed.getFirst().externalMessageId()).isEqualTo("msg-1");

        // When a subsequent batch starts with no remaining quota window, it throws
        // EmailSliceExpiredException
        assertThatThrownBy(() -> pacedAdapter.getMetadataBatch(List.of("msg-2"), control))
                .isInstanceOf(EmailSliceExpiredException.class);
    }

    @Test
    void transientRateLimitExtractsRetryAfterFromErrorMessageAndHeader() throws Exception {
        Instant start = Instant.parse("2026-11-02T14:31:33Z");
        Clock clock = Clock.fixed(start, ZoneOffset.UTC);
        GmailInboxAdapter timedAdapter =
                new GmailInboxAdapter(
                        gmail,
                        new GmailMimeDecoder(),
                        new SimpleMeterRegistry(),
                        new GmailRequestBudget(clock),
                        clock);

        // Case 1: Google JSON error message containing "Retry after <ISO-8601>"
        GoogleJsonError.ErrorInfo errorInfo = new GoogleJsonError.ErrorInfo();
        errorInfo.setReason("userRateLimitExceeded");
        GoogleJsonError details = new GoogleJsonError();
        details.setCode(403);
        details.setMessage("User-rate limit exceeded.  Retry after 2026-11-02T14:32:15.000Z");
        details.setErrors(List.of(errorInfo));
        GoogleJsonResponseException messageFailure =
                new GoogleJsonResponseException(
                        new HttpResponseException.Builder(403, "Forbidden", new HttpHeaders()), details);

        // Case 2: HTTP 429 with Retry-After delta-seconds header
        HttpHeaders headers = new HttpHeaders().setRetryAfter("45");
        GoogleJsonResponseException headerFailure =
                new GoogleJsonResponseException(
                        new HttpResponseException.Builder(429, "Too Many Requests", headers), details);

        Gmail.Users.Messages.Get firstGet = mock(Gmail.Users.Messages.Get.class);
        when(messages.get("me", "rate-limited-msg")).thenReturn(firstGet);
        when(firstGet.setFormat("metadata")).thenReturn(firstGet);
        when(firstGet.setMetadataHeaders(List.of("Delivered-To", "Authentication-Results", "From")))
                .thenReturn(firstGet);
        when(firstGet.execute()).thenThrow(messageFailure, headerFailure);

        assertThatThrownBy(() -> timedAdapter.getMetadataBatch(List.of("rate-limited-msg")))
                .isInstanceOfSatisfying(
                        EmailInboxUnavailableException.class,
                        ex ->
                                assertThat(ex.retryAfter()).contains(OffsetDateTime.parse("2026-11-02T14:32:15Z")));

        assertThatThrownBy(() -> timedAdapter.getMetadataBatch(List.of("rate-limited-msg")))
                .isInstanceOfSatisfying(
                        EmailInboxUnavailableException.class,
                        ex ->
                                assertThat(ex.retryAfter())
                                        .contains(OffsetDateTime.ofInstant(start.plusSeconds(45), ZoneOffset.UTC)));
    }
}
