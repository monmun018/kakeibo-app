package com.example.kakeibo.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.kakeibo.api.contract.auth.AuthDtos.RegisterRequest;
import com.example.kakeibo.contexts.identity.application.AuthApplicationService;
import com.example.kakeibo.contexts.identity.application.AuthApplicationService.AuthResult;
import com.example.kakeibo.contexts.identity.application.AuthApplicationService.RegisterCommand;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;

class AuthControllerTest {

  @Test
  void registrationUsesResolvedRemoteAddressInsteadOfForwardingHeaders() {
    AuthApplicationService service = mock(AuthApplicationService.class);
    Instant accessExpiry = Instant.parse("2026-07-20T00:00:00Z");
    Instant refreshExpiry = Instant.parse("2026-07-27T00:00:00Z");
    when(service.register(any()))
        .thenReturn(
            new AuthResult(
                UUID.randomUUID(),
                "access",
                "refresh",
                "Bearer",
                UUID.randomUUID(),
                0,
                accessExpiry,
                refreshExpiry,
                refreshExpiry,
                refreshExpiry));
    AuthController controller = new AuthController(service, 3600, false);
    MockHttpServletRequest servletRequest = new MockHttpServletRequest();
    servletRequest.setRemoteAddr("203.0.113.9");
    servletRequest.addHeader("X-Forwarded-For", "198.51.100.44");

    controller.register(
        new RegisterRequest("user@example.com", "password", "User", "en"), servletRequest);

    ArgumentCaptor<RegisterCommand> command = ArgumentCaptor.forClass(RegisterCommand.class);
    verify(service).register(command.capture());
    assertThat(command.getValue().clientIdentifier()).isEqualTo("203.0.113.9");
  }
}
