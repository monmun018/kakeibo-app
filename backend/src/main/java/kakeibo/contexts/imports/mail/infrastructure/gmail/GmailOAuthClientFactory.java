package kakeibo.contexts.imports.mail.infrastructure.gmail;

import com.google.api.client.auth.oauth2.TokenResponse;
import com.google.api.client.googleapis.auth.oauth2.GoogleCredential;
import com.google.api.client.googleapis.javanet.GoogleNetHttpTransport;
import com.google.api.client.http.HttpRequestInitializer;
import com.google.api.client.json.gson.GsonFactory;
import com.google.api.services.gmail.Gmail;
import com.google.api.services.gmail.GmailScopes;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Clock;
import java.util.List;
import kakeibo.platform.config.MailImportProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Builds the central mailbox client using configuration-backed readonly OAuth credentials. */
@Configuration
public class GmailOAuthClientFactory {

    static final List<String> READONLY_SCOPE = List.of(GmailScopes.GMAIL_READONLY);

    /** Creates the only Gmail client used by Mail Import from configuration-backed OAuth values. */
    @Bean
    public Gmail gmail(
            MailImportProperties properties, MeterRegistry meters, GmailRequestBudget requestBudget)
            throws Exception {
        if (properties.isEnabled()) properties.validateEnabledConfiguration();
        GoogleCredential.Builder builder =
                new GoogleCredential.Builder()
                        .setTransport(GoogleNetHttpTransport.newTrustedTransport())
                        .setJsonFactory(GsonFactory.getDefaultInstance())
                        .setClientSecrets(properties.getOauthClientId(), properties.getOauthClientSecret());
        TimedGoogleCredential credential = new TimedGoogleCredential(builder, meters);
        credential.setRefreshToken(properties.getOauthRefreshToken());
        credential = credential.createScoped(READONLY_SCOPE);
        TimedGoogleCredential readonlyCredential = credential;
        HttpRequestInitializer boundedRequests = boundedRequests(readonlyCredential, requestBudget);
        return new Gmail.Builder(
                        GoogleNetHttpTransport.newTrustedTransport(),
                        GsonFactory.getDefaultInstance(),
                        boundedRequests)
                .setApplicationName("kakeibo-mail-import")
                .build();
    }

    /** Wraps credential setup with the fixed network bounds required by one Mail Import request. */
    static HttpRequestInitializer boundedRequests(HttpRequestInitializer credentialInitializer) {
        return request -> {
            credentialInitializer.initialize(request);
            request.setConnectTimeout(5_000);
            request.setReadTimeout(30_000);
        };
    }

    /**
     * Creates the thread-confined deadline and smooth quota-unit budget shared by the client
     * initializer and inbox adapter.
     */
    @Bean
    GmailRequestBudget gmailRequestBudget(MailImportProperties properties) {
        return new GmailRequestBudget(Clock.systemUTC(), properties.getQuotaUnitsPerMinute());
    }

    /** Package-private overload preserving direct zero-arg factory invocation in unit tests. */
    GmailRequestBudget gmailRequestBudget() {
        return new GmailRequestBudget(Clock.systemUTC());
    }

    /** Applies credentials before deriving request timeouts from the current worker slice. */
    static HttpRequestInitializer boundedRequests(
            HttpRequestInitializer credentialInitializer, GmailRequestBudget requestBudget) {
        return request -> {
            credentialInitializer.initialize(request);
            requestBudget.initialize(request);
        };
    }

    /** Times the protected network refresh operation rather than its completion callback. */
    static final class TimedGoogleCredential extends GoogleCredential {
        private final MeterRegistry meters;

        TimedGoogleCredential(GoogleCredential.Builder builder, MeterRegistry meters) {
            super(builder);
            this.meters = meters;
        }

        /** Preserves actual refresh timing when the OAuth credential is narrowed to Gmail readonly. */
        @Override
        public TimedGoogleCredential createScoped(java.util.Collection<String> scopes) {
            GoogleCredential scoped = super.createScoped(scopes);
            TimedGoogleCredential timed = new TimedGoogleCredential(scoped.toBuilder(), meters);
            timed.setAccessToken(scoped.getAccessToken());
            timed.setRefreshToken(scoped.getRefreshToken());
            timed.setExpirationTimeMilliseconds(scoped.getExpirationTimeMilliseconds());
            return timed;
        }

        @Override
        protected TokenResponse executeRefreshToken() throws java.io.IOException {
            Timer.Sample sample = Timer.start(meters);
            String outcome = "failure";
            try {
                TokenResponse response = super.executeRefreshToken();
                outcome = "success";
                return response;
            } finally {
                Counter.builder("kakeibo_mail_import_gmail_requests_total")
                        .tag("operation", "refresh")
                        .tag("outcome", outcome)
                        .register(meters)
                        .increment();
                sample.stop(
                        Timer.builder("kakeibo_mail_import_gmail_duration_seconds")
                                .tag("operation", "refresh")
                                .register(meters));
            }
        }
    }
}
