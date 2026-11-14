package kakeibo.contexts.imports.mail.infrastructure.gmail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.google.api.client.http.GenericUrl;
import com.google.api.client.http.HttpRequest;
import com.google.api.client.testing.http.MockHttpTransport;
import com.google.api.client.testing.http.MockLowLevelHttpRequest;
import com.google.api.client.testing.http.MockLowLevelHttpResponse;
import java.io.IOException;
import org.junit.jupiter.api.Test;

class ConfiguredLiveOAuthGrantTest {
    @Test
    void tokenInfoRequestsUseTheSameBoundedTimeoutsAsGmailRequests() throws IOException {
        HttpRequest request =
                new MockHttpTransport()
                        .createRequestFactory(ConfiguredLiveOAuthGrant.tokenInfoRequestInitializer())
                        .buildGetRequest(new GenericUrl("https://oauth2.googleapis.com/tokeninfo"));

        assertThat(request.getConnectTimeout()).isEqualTo(5_000);
        assertThat(request.getReadTimeout()).isEqualTo(30_000);
    }

    @Test
    void tokenInfoInspectionUsesOneRedactedFailureMessageForTransportErrors() {
        String transientToken = "transient-token-not-evidence";
        MockLowLevelHttpRequest failure =
                new MockLowLevelHttpRequest() {
                    @Override
                    public MockLowLevelHttpResponse execute() throws IOException {
                        throw new IOException("network unavailable: " + transientToken);
                    }
                };
        MockHttpTransport transport =
                new MockHttpTransport.Builder().setLowLevelHttpRequest(failure).build();

        assertThatThrownBy(
                        () ->
                                ConfiguredLiveOAuthGrant.tokenInfoInspector(transport)
                                        .inspectGrantedScopes(transientToken))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Live Gmail gate could not inspect actual OAuth grant")
                .hasMessageNotContaining(transientToken);
    }
}
