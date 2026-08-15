package kakeibo.contexts.imports.mail.infrastructure.gmail;

import java.io.IOException;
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

  private final HttpClient httpClient;

  /** Constructs the verification client with a default redirect-following HTTP client. */
  public HttpGoogleVerificationClient() {
    this(
        HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL)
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
      HttpRequest request =
          HttpRequest.newBuilder(verificationUri)
              .timeout(TIMEOUT)
              .header("User-Agent", USER_AGENT)
              .POST(HttpRequest.BodyPublishers.noBody())
              .build();

      HttpResponse<String> response =
          httpClient.send(request, HttpResponse.BodyHandlers.ofString());

      int statusCode = response.statusCode();
      String body = response.body();

      if (statusCode == 200
          && body != null
          && (body.contains("Confirmation Success") || body.contains("may now forward mail"))) {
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
}
