package com.example.kakeibo.platform.observability;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.kakeibo.api.controller.AuthController;
import com.example.kakeibo.api.controller.GlobalExceptionHandler;
import com.example.kakeibo.contexts.identity.application.AuthApplicationService;
import com.example.kakeibo.contexts.identity.application.AuthApplicationService.AuthResult;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class MutationObservabilityMockMvcTest {

  private MockMvc mockMvc;
  private AuthApplicationService authApplicationService;
  private SimpleMeterRegistry meterRegistry;
  private HttpObservabilityProperties observabilityProperties;

  @BeforeEach
  void setUp() {
    authApplicationService = org.mockito.Mockito.mock(AuthApplicationService.class);
    meterRegistry = new SimpleMeterRegistry();
    observabilityProperties = new HttpObservabilityProperties();

    AuthController target = new AuthController(authApplicationService, 604800, false);
    AspectJProxyFactory factory = new AspectJProxyFactory(target);
    factory.addAspect(new MutationMetricsAspect(meterRegistry));
    AuthController proxied = factory.getProxy();

    mockMvc =
        MockMvcBuilders.standaloneSetup(proxied)
            .setControllerAdvice(new GlobalExceptionHandler())
            .addFilter(new RequestCorrelationFilter(observabilityProperties))
            .build();
  }

  @Test
  void loginSuccessAddsRequestIdHeaderAndRecordsSuccessMetric() throws Exception {
    when(authApplicationService.login(any()))
        .thenReturn(
            new AuthResult(
                UUID.fromString("00000000-0000-0000-0000-000000000001"),
                "access",
                "refresh",
                "Bearer",
                UUID.fromString("00000000-0000-0000-0000-000000000002"),
                0,
                Instant.parse("2026-07-12T01:00:00Z"),
                Instant.parse("2026-07-19T00:00:00Z"),
                Instant.parse("2026-07-19T00:00:00Z"),
                Instant.parse("2026-07-25T00:00:00Z")));

    mockMvc
        .perform(
            post("/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                                {"email":"user@example.com","password":"password123"}
                """))
        .andExpect(status().isOk())
        .andExpect(header().exists(RequestCorrelationFilter.REQUEST_ID_HEADER))
        .andExpect(header().string("Set-Cookie", org.hamcrest.Matchers.containsString("HttpOnly")))
        .andExpect(jsonPath("$.accessToken").value("access"))
        .andExpect(jsonPath("$.refreshToken").doesNotExist());

    assertThat(
            meterRegistry
                .get("kakeibo_mutation_total")
                .tag("action", "auth.login")
                .tag("result", "success")
                .tag("error_code", "NONE")
                .counter()
                .count())
        .isEqualTo(1.0);
  }

  @Test
  void loginBadRequestRecordsErrorMetric() throws Exception {
    when(authApplicationService.login(any()))
        .thenThrow(new IllegalArgumentException("Invalid credentials"));

    mockMvc
        .perform(
            post("/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                                {"email":"user@example.com","password":"password123"}
                                """))
        .andExpect(status().isBadRequest())
        .andExpect(header().exists(RequestCorrelationFilter.REQUEST_ID_HEADER));

    assertThat(
            meterRegistry
                .get("kakeibo_mutation_total")
                .tag("action", "auth.login")
                .tag("result", "error")
                .tag("error_code", "BAD_REQUEST")
                .counter()
                .count())
        .isEqualTo(1.0);
  }
}
