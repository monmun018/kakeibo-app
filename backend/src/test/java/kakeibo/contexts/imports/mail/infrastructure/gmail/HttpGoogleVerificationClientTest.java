package kakeibo.contexts.imports.mail.infrastructure.gmail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class HttpGoogleVerificationClientTest {

  private final HttpClient httpClient = mock(HttpClient.class);

  @SuppressWarnings("unchecked")
  private final HttpResponse<String> httpResponse = mock(HttpResponse.class);

  private HttpGoogleVerificationClient client;

  @BeforeEach
  void setUp() {
    client = new HttpGoogleVerificationClient(httpClient);
  }

  @Test
  void returnsTrueWhenGoogleRespondsWith200AndConfirmationSuccess() throws Exception {
    when(httpResponse.statusCode()).thenReturn(200);
    when(httpResponse.body())
        .thenReturn(
            "<html><title>Confirmation Success!</title><body>user@gmail.com may now forward mail"
                + " to kakeibo+123@gmail.com</body></html>");
    when(httpClient.send(any(), any(HttpResponse.BodyHandler.class))).thenReturn(httpResponse);

    boolean result = client.confirm(URI.create("https://mail-settings.google.com/mail/vf-test"));

    assertThat(result).isTrue();
  }

  @Test
  void returnsFalseWhenGoogleRespondsWithNon200() throws Exception {
    when(httpResponse.statusCode()).thenReturn(404);
    when(httpResponse.body()).thenReturn("Not Found");
    when(httpClient.send(any(), any(HttpResponse.BodyHandler.class))).thenReturn(httpResponse);

    boolean result = client.confirm(URI.create("https://mail-settings.google.com/mail/vf-test"));

    assertThat(result).isFalse();
  }

  @Test
  void returnsFalseWhenGoogleRespondsWith200ButWithoutSuccessBody() throws Exception {
    when(httpResponse.statusCode()).thenReturn(200);
    when(httpResponse.body()).thenReturn("<html><body>Unexpected content</body></html>");
    when(httpClient.send(any(), any(HttpResponse.BodyHandler.class))).thenReturn(httpResponse);

    boolean result = client.confirm(URI.create("https://mail-settings.google.com/mail/vf-test"));

    assertThat(result).isFalse();
  }

  @Test
  void returnsFalseWhenIOExceptionOccurs() throws Exception {
    when(httpClient.send(any(), any(HttpResponse.BodyHandler.class)))
        .thenThrow(new IOException("Connection timed out"));

    boolean result = client.confirm(URI.create("https://mail-settings.google.com/mail/vf-test"));

    assertThat(result).isFalse();
  }
}
