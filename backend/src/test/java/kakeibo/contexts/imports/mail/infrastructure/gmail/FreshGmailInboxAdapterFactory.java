package kakeibo.contexts.imports.mail.infrastructure.gmail;

import com.google.api.client.googleapis.auth.oauth2.GoogleCredential;
import com.google.api.client.googleapis.javanet.GoogleNetHttpTransport;
import com.google.api.client.http.HttpRequestInitializer;
import com.google.api.client.json.gson.GsonFactory;
import com.google.api.services.gmail.Gmail;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import kakeibo.platform.config.MailImportProperties;

/**
 * Creates a client that has no process-local Gmail credential state and must refresh before its
 * first authenticated request.
 */
@FunctionalInterface
interface FreshGmailInboxAdapterFactory {

    /** Returns an adapter backed by a newly-created, deliberately expired OAuth access credential. */
    GmailInboxAdapter createWithExpiredAccessToken();

    /** Builds the production-shaped restart client from the durable configured refresh credential. */
    static FreshGmailInboxAdapterFactory configured(
            MailImportProperties properties, GmailMimeDecoder decoder, MeterRegistry meters) {
        return () -> {
            try {
                GoogleCredential.Builder builder =
                        new GoogleCredential.Builder()
                                .setTransport(GoogleNetHttpTransport.newTrustedTransport())
                                .setJsonFactory(GsonFactory.getDefaultInstance())
                                .setClientSecrets(properties.getOauthClientId(), properties.getOauthClientSecret());
                GmailOAuthClientFactory.TimedGoogleCredential credential =
                        new GmailOAuthClientFactory.TimedGoogleCredential(builder, meters);
                credential.setRefreshToken(properties.getOauthRefreshToken());
                credential = credential.createScoped(GmailOAuthClientFactory.READONLY_SCOPE);
                credential.setAccessToken("expired-after-restart");
                credential.setExpirationTimeMilliseconds(0L);
                GmailRequestBudget requestBudget = new GmailRequestBudget(Clock.systemUTC());
                HttpRequestInitializer initializer =
                        GmailOAuthClientFactory.boundedRequests(credential, requestBudget);
                Gmail gmail =
                        new Gmail.Builder(
                                        GoogleNetHttpTransport.newTrustedTransport(),
                                        GsonFactory.getDefaultInstance(),
                                        initializer)
                                .setApplicationName("kakeibo-mail-import")
                                .build();
                return new GmailInboxAdapter(gmail, decoder, meters, requestBudget);
            } catch (Exception failure) {
                throw new IllegalStateException("Could not create isolated Gmail restart client", failure);
            }
        };
    }
}
