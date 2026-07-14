package com.example.kakeibo.api.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.kakeibo.contexts.identity.application.AuthApplicationService;
import com.example.kakeibo.contexts.identity.application.AuthApplicationService.AuthResult;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class BffAuthControllerTest {

    private AuthApplicationService authApplicationService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        authApplicationService = mock(AuthApplicationService.class);
        mockMvc = MockMvcBuilders.standaloneSetup(
                        new BffAuthController(authApplicationService, "test-bff-secret"))
                .build();
    }

    @Test
    void rejectsMissingBffSecret() throws Exception {
        mockMvc.perform(post("/internal/bff/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"user@example.com\",\"password\":\"password123\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void returnsCompleteTokenSetOnlyWithValidBffSecret() throws Exception {
        when(authApplicationService.login(any())).thenReturn(new AuthResult(
                UUID.fromString("00000000-0000-0000-0000-000000000001"),
                "access",
                "refresh",
                "Bearer",
                Instant.parse("2026-07-12T01:00:00Z"),
                Instant.parse("2026-07-19T00:00:00Z")));

        mockMvc.perform(post("/internal/bff/auth/login")
                        .header("X-BFF-Secret", "test-bff-secret")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"user@example.com\",\"password\":\"password123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value("00000000-0000-0000-0000-000000000001"))
                .andExpect(jsonPath("$.accessToken").value("access"))
                .andExpect(jsonPath("$.refreshToken").value("refresh"))
                .andExpect(jsonPath("$.accessTokenExpiresAt").isNumber())
                .andExpect(jsonPath("$.refreshTokenExpiresAt").isNumber());
    }
}
