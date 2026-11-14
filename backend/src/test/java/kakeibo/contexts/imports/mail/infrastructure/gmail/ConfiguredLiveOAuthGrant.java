package kakeibo.contexts.imports.mail.infrastructure.gmail;
import com.google.api.client.googleapis.auth.oauth2.GoogleCredential;
import com.google.api.client.googleapis.javanet.GoogleNetHttpTransport;
import com.google.api.client.http.GenericUrl;
import com.google.api.client.http.HttpRequestFactory;
import com.google.api.client.http.HttpRequestInitializer;
import com.google.api.client.http.HttpResponse;
import com.google.api.client.http.HttpTransport;
import com.google.api.client.json.JsonObjectParser;
import com.google.api.client.json.gson.GsonFactory;
import io.micrometer.core.instrument.MeterRegistry;
import java.io.IOException;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.stream.Collectors;
import kakeibo.platform.config.MailImportProperties;

/** Builds the test-only live gate boundary that refreshes and inspects a configured OAuth grant. */
final class ConfiguredLiveOAuthGrant {
    private static final String TOKEN_INFO_ENDPOINT = "https://oauth2.googleapis.com/tokeninfo";
    private static final int CONNECT_TIMEOUT_MILLIS = 5_000;
    private static final int READ_TIMEOUT_MILLIS = 30_000;
    private static final String TOKEN_INFO_FAILURE_MESSAGE =
            "Live Gmail gate could not inspect actual OAuth grant";

    private ConfiguredLiveOAuthGrant() {}

    /** Creates a refresher backed by the durable configured refresh credential. */
    static OAuthAccessTokenRefresher refresher(
            MailImportProperties properties, MeterRegistry meters) {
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
                if (!credential.refreshToken() || credential.getAccessToken() == null)
                    throw new IllegalStateException("Live Gmail gate could not refresh OAuth credential");
                return credential.getAccessToken();
            } catch (IOException failure) {
                throw new IllegalStateException("Live Gmail gate could not refresh OAuth credential");
            } catch (Exception failure) {
                throw new IllegalStateException("Live Gmail gate could not initialize OAuth credential");
            }
        };
    }

    /** Creates the Google token metadata inspector used only after the live gate opt-in. */
    static OAuthScopeInspector tokenInfoInspector() {
        try {
            return tokenInfoInspector(GoogleNetHttpTransport.newTrustedTransport());
        } catch (Exception failure) {
            throw new IllegalStateException(TOKEN_INFO_FAILURE_MESSAGE);
        }
    }

    /** Creates a scope inspector over the supplied transport so request policy remains testable. */
    static OAuthScopeInspector tokenInfoInspector(HttpTransport transport) {
        return accessToken -> {
            try {
                HttpRequestFactory requests = transport.createRequestFactory(tokenInfoRequestInitializer());
                GenericUrl endpoint = new GenericUrl(TOKEN_INFO_ENDPOINT);
                endpoint.set("access_token", accessToken);
                HttpResponse response = requests.buildGetRequest(endpoint).execute();
                try {
                    TokenInfo tokenInfo = response.parseAs(TokenInfo.class);
                    if (tokenInfo.scope == null) return Set.of();
                    return Arrays.stream(tokenInfo.scope.trim().split("\\s+"))
                            .filter(scope -> !scope.isBlank())
                            .collect(Collectors.toCollection(LinkedHashSet::new));
                } finally {
                    response.disconnect();
                }
            } catch (Exception failure) {
                throw new IllegalStateException(TOKEN_INFO_FAILURE_MESSAGE);
            }
        };
    }

    /** Applies bounded request policy to the token metadata query. */
    static HttpRequestInitializer tokenInfoRequestInitializer() {
        return request -> {
            request.setParser(new JsonObjectParser(GsonFactory.getDefaultInstance()));
            request.setConnectTimeout(CONNECT_TIMEOUT_MILLIS);
            request.setReadTimeout(READ_TIMEOUT_MILLIS);
        };
    }

    /** Google tokeninfo response subset used to obtain the server-authoritative scope list. */
    public static final class TokenInfo {
        public String scope;
    }
}
