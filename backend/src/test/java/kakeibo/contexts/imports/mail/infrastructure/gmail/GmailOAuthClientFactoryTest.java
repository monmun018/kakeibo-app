package kakeibo.contexts.imports.mail.infrastructure.gmail;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.google.api.client.googleapis.auth.oauth2.GoogleCredential;
import com.google.api.client.http.GenericUrl;
import com.google.api.client.http.javanet.NetHttpTransport;
import com.google.api.client.json.gson.GsonFactory;
import com.google.api.services.gmail.GmailScopes;
import com.sun.net.httpserver.HttpServer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

class GmailOAuthClientFactoryTest {

    @Test
    void readonlyScopingPreservesTimedCredentialSubtype() {
        var credential =
                new GmailOAuthClientFactory.TimedGoogleCredential(
                        new GoogleCredential.Builder()
                                .setTransport(new NetHttpTransport())
                                .setJsonFactory(GsonFactory.getDefaultInstance())
                                .setClientSecrets("id", "secret"),
                        new SimpleMeterRegistry());

        assertThat(credential.createScoped(List.of(GmailScopes.GMAIL_READONLY)))
                .isInstanceOf(GmailOAuthClientFactory.TimedGoogleCredential.class);
    }

    @Test
    void factoryUsesOnlyTheExplicitReadonlyGmailScope() {
        assertThat(GmailOAuthClientFactory.READONLY_SCOPE).containsExactly(GmailScopes.GMAIL_READONLY);
    }

    @Test
    void boundedRequestInitializerSetsFiveSecondConnectAndThirtySecondReadTimeouts()
            throws Exception {
        var request =
                new NetHttpTransport()
                        .createRequestFactory()
                        .buildGetRequest(new GenericUrl("http://localhost"));

        GmailOAuthClientFactory.boundedRequests(ignored -> {}).initialize(request);

        assertThat(request.getConnectTimeout()).isEqualTo(5_000);
        assertThat(request.getReadTimeout()).isEqualTo(30_000);
    }

    @Test
    void refreshOperationRecordsSuccessAndFailureAroundTheActualTokenRequest() throws Exception {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        try (TokenServer success =
                new TokenServer(200, "{\"access_token\":\"access\",\"expires_in\":3600}")) {
            assertThat(credential(success.url(), registry).executeRefreshToken().getAccessToken())
                    .isEqualTo("access");
        }
        try (TokenServer failure = new TokenServer(500, "{\"error\":\"unavailable\"}")) {
            assertThatThrownBy(() -> credential(failure.url(), registry).executeRefreshToken())
                    .isInstanceOf(IOException.class);
        }
        assertThat(
                        registry
                                .get("kakeibo_mail_import_gmail_requests_total")
                                .tags("operation", "refresh", "outcome", "success")
                                .counter()
                                .count())
                .isEqualTo(1);
        assertThat(
                        registry
                                .get("kakeibo_mail_import_gmail_requests_total")
                                .tags("operation", "refresh", "outcome", "failure")
                                .counter()
                                .count())
                .isEqualTo(1);
        assertThat(
                        registry
                                .get("kakeibo_mail_import_gmail_duration_seconds")
                                .tag("operation", "refresh")
                                .timer()
                                .count())
                .isEqualTo(2);
    }

    private GmailOAuthClientFactory.TimedGoogleCredential credential(
            String tokenUrl, SimpleMeterRegistry registry) {
        var builder =
                new GoogleCredential.Builder()
                        .setTransport(new NetHttpTransport())
                        .setJsonFactory(GsonFactory.getDefaultInstance())
                        .setClientSecrets("id", "secret")
                        .setTokenServerEncodedUrl(tokenUrl);
        var credential = new GmailOAuthClientFactory.TimedGoogleCredential(builder, registry);
        credential.setRefreshToken("refresh");
        return credential;
    }

    private static final class TokenServer implements AutoCloseable {
        private final HttpServer server;

        TokenServer(int status, String response) throws IOException {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext(
                    "/token",
                    exchange -> {
                        byte[] body = response.getBytes(StandardCharsets.UTF_8);
                        exchange.sendResponseHeaders(status, body.length);
                        exchange.getResponseBody().write(body);
                        exchange.close();
                    });
            server.start();
        }

        String url() {
            return "http://127.0.0.1:" + server.getAddress().getPort() + "/token";
        }

        @Override
        public void close() {
            server.stop(0);
        }
    }
}
