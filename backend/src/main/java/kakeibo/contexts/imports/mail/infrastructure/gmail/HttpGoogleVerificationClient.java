package kakeibo.contexts.imports.mail.infrastructure.gmail;

import java.io.IOException;
import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import kakeibo.contexts.imports.mail.application.port.GoogleVerificationClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Executes automated HTTP confirmation requests against Google's forwarding verification endpoints
 * using Java's standard {@link HttpClient}.
 */
@Component
public class HttpGoogleVerificationClient implements GoogleVerificationClient {
    private static final Logger log = LoggerFactory.getLogger(HttpGoogleVerificationClient.class);
    private static final Duration TIMEOUT = Duration.ofSeconds(10);
    private static final String USER_AGENT = "Mozilla/5.0 (compatible; Kakeibo/1.0)";
    private static final int HTTP_OK_STATUS = 200;

    private final HttpClient httpClient;

    /**
     * Constructs the verification client with a default redirect-following HTTP client and cookie
     * manager.
     */
    public HttpGoogleVerificationClient() {
        this(
                HttpClient.newBuilder()
                        .followRedirects(HttpClient.Redirect.ALWAYS)
                        .cookieHandler(new CookieManager())
                        .connectTimeout(TIMEOUT)
                        .build());
    }

    /**
     * Constructs the verification client with an injected HTTP client instance for testing.
     *
     * @param httpClient the configured HTTP client to use for confirmation requests
     */
    public HttpGoogleVerificationClient(HttpClient httpClient) {
        this.httpClient = httpClient;
    }

    /** {@inheritDoc} */
    @Override
    public boolean confirm(URI verificationUri) {
        try {
            // Step 1: GET to follow redirects (e.g. mail-settings.google.com -> mail.google.com) and
            // establish session cookies
            HttpRequest getRequest =
                    HttpRequest.newBuilder(verificationUri)
                            .timeout(TIMEOUT)
                            .header("User-Agent", USER_AGENT)
                            .GET()
                            .build();

            HttpResponse<String> getResponse =
                    httpClient.send(getRequest, HttpResponse.BodyHandlers.ofString());

            if (isSuccess(getResponse.statusCode(), getResponse.body())) {
                log.info(
                        "Google forwarding verification confirmed on initial GET for URI: {}",
                        verificationUri.getHost());
                return true;
            }

            // Step 2: POST form confirmation to the canonical target URI
            URI targetUri = getResponse.uri() != null ? getResponse.uri() : verificationUri;
            HttpRequest postRequest =
                    HttpRequest.newBuilder(targetUri)
                            .timeout(TIMEOUT)
                            .header("User-Agent", USER_AGENT)
                            .header("Content-Type", "application/x-www-form-urlencoded")
                            .POST(HttpRequest.BodyPublishers.noBody())
                            .build();

            HttpResponse<String> postResponse =
                    httpClient.send(postRequest, HttpResponse.BodyHandlers.ofString());

            int statusCode = postResponse.statusCode();
            String body = postResponse.body();

            if (isSuccess(statusCode, body)) {
                log.info(
                        "Google forwarding verification confirmed successfully for URI: {}",
                        verificationUri.getHost());
                return true;
            }

            log.warn(
                    "Google forwarding verification returned status {} with body snippet: {}",
                    statusCode,
                    body != null ? body.substring(0, Math.min(body.length(), 200)) : "null");
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.error("Interrupted while executing Google forwarding verification request", e);
            return false;
        } catch (IOException e) {
            log.error("I/O error while executing Google forwarding verification request", e);
            return false;
        }
    }

    private boolean isSuccess(int statusCode, String body) {
        return statusCode == HTTP_OK_STATUS
                && body != null
                && (body.contains("Confirmation Success") || body.contains("may now forward mail"));
    }
}
