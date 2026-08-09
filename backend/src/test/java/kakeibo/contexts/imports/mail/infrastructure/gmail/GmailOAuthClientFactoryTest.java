package kakeibo.contexts.imports.mail.infrastructure.gmail;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.api.client.googleapis.auth.oauth2.GoogleCredential;
import com.google.api.client.http.javanet.NetHttpTransport;
import com.google.api.client.json.gson.GsonFactory;
import com.google.api.services.gmail.GmailScopes;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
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

    assertThat(credential.createScoped(java.util.List.of(GmailScopes.GMAIL_READONLY)))
        .isInstanceOf(GmailOAuthClientFactory.TimedGoogleCredential.class);
  }
}
