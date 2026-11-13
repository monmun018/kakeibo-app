package kakeibo.platform.observability;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.FilterChain;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class RequestCorrelationFilterTest {

    private final RequestCorrelationFilter filter =
            new RequestCorrelationFilter(new HttpObservabilityProperties());

    @Test
    void keepsProvidedRequestIdAndCleansMdc() throws Exception {
        String requestId = UUID.randomUUID().toString();
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/transactions");
        request.addHeader(RequestCorrelationFilter.REQUEST_ID_HEADER, requestId);
        MockHttpServletResponse response = new MockHttpServletResponse();

        FilterChain chain =
                (req, res) -> {
                    assertThat(MDC.get("requestId")).isEqualTo(requestId);
                    assertThat(MDC.get("httpMethod")).isEqualTo("POST");
                    assertThat(MDC.get("httpPath")).isEqualTo("/transactions");
                };

        filter.doFilter(request, response, chain);

        assertThat(response.getHeader(RequestCorrelationFilter.REQUEST_ID_HEADER)).isEqualTo(requestId);
        assertThat(MDC.get("requestId")).isNull();
        assertThat(MDC.get("httpMethod")).isNull();
        assertThat(MDC.get("httpPath")).isNull();
    }

    @Test
    void generatesRequestIdWhenMissing() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("PATCH", "/users/me");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(
                request,
                response,
                (req, res) -> {
                    // no-op
                });

        String generated = response.getHeader(RequestCorrelationFilter.REQUEST_ID_HEADER);
        assertThat(generated).isNotBlank();
        assertThat(UUID.fromString(generated)).isNotNull();
    }
}
