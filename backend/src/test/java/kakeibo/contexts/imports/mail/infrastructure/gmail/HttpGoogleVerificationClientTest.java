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
    private final HttpResponse<String> getResponse = mock(HttpResponse.class);

    @SuppressWarnings("unchecked")
    private final HttpResponse<String> postResponse = mock(HttpResponse.class);

    private HttpGoogleVerificationClient client;

    @BeforeEach
    void setUp() {
        client = new HttpGoogleVerificationClient(httpClient);
    }

    @Test
    void returnsTrueWhenInitialGetAlreadyContainsSuccess() throws Exception {
        when(getResponse.statusCode()).thenReturn(200);
        when(getResponse.body())
                .thenReturn(
                        "<html><title>Confirmation Success!</title><body>user@gmail.com may now forward mail"
                                + " to kakeibo+123@gmail.com</body></html>");
        when(httpClient.send(any(), any(HttpResponse.BodyHandler.class))).thenReturn(getResponse);

        boolean result = client.confirm(URI.create("https://mail-settings.google.com/mail/vf-test"));

        assertThat(result).isTrue();
    }

    @Test
    void returnsTrueWhenGetReturnsFormAndSubsequentPostConfirmsSuccess() throws Exception {
        when(getResponse.statusCode()).thenReturn(200);
        when(getResponse.uri()).thenReturn(URI.create("https://mail.google.com/mail/vf-test"));
        when(getResponse.body())
                .thenReturn(
                        "<html><title>Confirmation</title><body><form method=\"post\"><input type=\"submit\" value=\"Confirm\"></form></body></html>");

        when(postResponse.statusCode()).thenReturn(200);
        when(postResponse.body())
                .thenReturn(
                        "<html><title>Confirmation Success!</title><body>user@gmail.com may now forward mail"
                                + " to kakeibo+123@gmail.com</body></html>");

        when(httpClient.send(any(), any(HttpResponse.BodyHandler.class)))
                .thenReturn(getResponse, postResponse);

        boolean result = client.confirm(URI.create("https://mail-settings.google.com/mail/vf-test"));

        assertThat(result).isTrue();
    }

    @Test
    void returnsFalseWhenBothGetAndPostFail() throws Exception {
        when(getResponse.statusCode()).thenReturn(200);
        when(getResponse.uri()).thenReturn(URI.create("https://mail.google.com/mail/vf-test"));
        when(getResponse.body()).thenReturn("<html><title>Confirmation</title></html>");

        when(postResponse.statusCode()).thenReturn(400);
        when(postResponse.body()).thenReturn("Bad Request");

        when(httpClient.send(any(), any(HttpResponse.BodyHandler.class)))
                .thenReturn(getResponse, postResponse);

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
