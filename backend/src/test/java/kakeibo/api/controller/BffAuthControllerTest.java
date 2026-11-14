package kakeibo.api.controller;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.UUID;
import java.util.stream.Stream;
import kakeibo.contexts.identity.auth.application.AuthCommandService;
import kakeibo.contexts.identity.auth.application.AuthCommandService.AuthResult;
import kakeibo.contexts.identity.auth.application.AuthCommandService.GoogleLoginCommand;
import kakeibo.contexts.identity.auth.application.AuthCommandService.LoginCommand;
import kakeibo.contexts.identity.auth.application.AuthCommandService.LogoutCommand;
import kakeibo.contexts.identity.auth.application.AuthCommandService.RefreshCommand;
import kakeibo.contexts.identity.auth.application.AuthCommandService.RegisterCommand;
import kakeibo.contexts.identity.auth.application.RefreshGrantException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class BffAuthControllerTest {

    private static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID FAMILY_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final UUID ROTATION_ID = UUID.fromString("00000000-0000-0000-0000-000000000003");
    private static final Instant ACCESS_EXPIRES_AT = Instant.parse("2026-07-12T01:00:00Z");
    private static final Instant REFRESH_EXPIRES_AT = Instant.parse("2026-07-19T00:00:00Z");
    private static final Instant ABSOLUTE_EXPIRES_AT = Instant.parse("2026-07-25T00:00:00Z");

    private AuthCommandService authCommandService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        authCommandService = mock(AuthCommandService.class);
        mockMvc =
                MockMvcBuilders.standaloneSetup(
                                new BffAuthController(authCommandService, "test-bff-secret"))
                        .setControllerAdvice(new GlobalExceptionHandler())
                        .build();
    }

    @Test
    void rejectsMissingBffSecret() throws Exception {
        mockMvc
                .perform(
                        post("/internal/bff/auth/login")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"email\":\"user@example.com\",\"password\":\"password123\"}"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(authCommandService);
    }

    @Test
    void rejectsIncorrectBffSecret() throws Exception {
        mockMvc
                .perform(
                        post("/internal/bff/auth/login")
                                .header("X-BFF-Secret", "wrong-secret")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"email\":\"user@example.com\",\"password\":\"password123\"}"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(authCommandService);
    }

    @ParameterizedTest
    @MethodSource("protectedOperations")
    void protectsEveryBffOperation(String path, String body) throws Exception {
        mockMvc
                .perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(authCommandService);
    }

    @Test
    void returnsCompleteTokenSetOnlyWithValidBffSecret() throws Exception {
        when(authCommandService.login(any()))
                .thenReturn(
                        new AuthResult(
                                USER_ID,
                                "access",
                                "refresh",
                                "Bearer",
                                FAMILY_ID,
                                0,
                                ACCESS_EXPIRES_AT,
                                REFRESH_EXPIRES_AT,
                                REFRESH_EXPIRES_AT,
                                ABSOLUTE_EXPIRES_AT));

        mockMvc
                .perform(
                        post("/internal/bff/auth/login")
                                .header("X-BFF-Secret", "test-bff-secret")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"email\":\"user@example.com\",\"password\":\"password123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value("00000000-0000-0000-0000-000000000001"))
                .andExpect(jsonPath("$.accessToken").value("access"))
                .andExpect(jsonPath("$.refreshToken").value("refresh"))
                .andExpect(jsonPath("$.accessTokenExpiresAt").value(ACCESS_EXPIRES_AT.toEpochMilli()))
                .andExpect(jsonPath("$.refreshTokenExpiresAt").value(REFRESH_EXPIRES_AT.toEpochMilli()))
                .andExpect(jsonPath("$.familyId").value(FAMILY_ID.toString()))
                .andExpect(jsonPath("$.refreshTokenGeneration").value(0))
                .andExpect(jsonPath("$.idleExpiresAt").value(REFRESH_EXPIRES_AT.toEpochMilli()))
                .andExpect(jsonPath("$.absoluteExpiresAt").value(ABSOLUTE_EXPIRES_AT.toEpochMilli()))
                .andExpect(jsonPath("$.tokenType").value("Bearer"));
        verify(authCommandService).login(eq(new LoginCommand("user@example.com", "password123")));
    }

    @Test
    void delegatesRegister() throws Exception {
        when(authCommandService.register(any())).thenReturn(authResult());
        mockMvc
                .perform(
                        authorizedPost(
                                "/internal/bff/auth/register",
                                """
                                {"email":"new@example.com","password":"password123","name":"New User","locale":"vi","clientIdentifier":"203.0.113.9"}
                                """))
                .andExpect(status().isOk());
        verify(authCommandService)
                .register(
                        eq(
                                new RegisterCommand(
                                        "new@example.com", "password123", "New User", "vi", "203.0.113.9")));
    }

    @Test
    void delegatesGoogleLogin() throws Exception {
        when(authCommandService.googleLogin(any())).thenReturn(authResult());
        mockMvc
                .perform(
                        authorizedPost(
                                "/internal/bff/auth/google", "{\"idToken\":\"google-token\",\"locale\":\"ja\"}"))
                .andExpect(status().isOk());
        verify(authCommandService).googleLogin(eq(new GoogleLoginCommand("google-token", "ja")));
    }

    @Test
    void delegatesRefresh() throws Exception {
        when(authCommandService.refresh(any())).thenReturn(authResult());
        mockMvc
                .perform(
                        authorizedPost(
                                "/internal/bff/auth/refresh",
                                """
                                {"refreshToken":"refresh-in","rotationRequestId":"00000000-0000-0000-0000-000000000003"}
                                """))
                .andExpect(status().isOk());
        verify(authCommandService).refresh(eq(new RefreshCommand("refresh-in", ROTATION_ID, null)));
    }

    @ParameterizedTest
    @MethodSource("terminalGrantCodes")
    void mapsTerminalRefreshGrantFailuresToStableBadRequestCodes(RefreshGrantException.Code code)
            throws Exception {
        when(authCommandService.refresh(any()))
                .thenThrow(new RefreshGrantException(code, "Refresh grant rejected"));

        mockMvc
                .perform(
                        authorizedPost(
                                "/internal/bff/auth/refresh",
                                """
                                {"refreshToken":"sensitive-token","rotationRequestId":"00000000-0000-0000-0000-000000000003"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value(code.wireCode()))
                .andExpect(jsonPath("$.error.message").value("Refresh grant rejected"));
    }

    @Test
    void delegatesLogoutAndReturnsNoContent() throws Exception {
        mockMvc
                .perform(authorizedPost("/internal/bff/auth/logout", "{\"refreshToken\":\"refresh-in\"}"))
                .andExpect(status().isNoContent());
        verify(authCommandService).logout(eq(new LogoutCommand("refresh-in")));
    }

    private MockHttpServletRequestBuilder authorizedPost(
            String path, String body) {
        return post(path)
                .header("X-BFF-Secret", "test-bff-secret")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
    }

    private static AuthResult authResult() {
        return new AuthResult(
                USER_ID,
                "access",
                "refresh",
                "Bearer",
                FAMILY_ID,
                1,
                ACCESS_EXPIRES_AT,
                REFRESH_EXPIRES_AT,
                REFRESH_EXPIRES_AT,
                ABSOLUTE_EXPIRES_AT);
    }

    private static Stream<Arguments> protectedOperations() {
        return Stream.of(
                Arguments.of(
                        "/internal/bff/auth/register",
                        "{\"email\":\"new@example.com\",\"password\":\"password123\",\"clientIdentifier\":\"unknown\"}"),
                Arguments.of("/internal/bff/auth/google", "{\"idToken\":\"google-token\"}"),
                Arguments.of(
                        "/internal/bff/auth/refresh",
                        """
                                                {"refreshToken":"refresh-in","rotationRequestId":"00000000-0000-0000-0000-000000000003"}
                                                """),
                Arguments.of("/internal/bff/auth/logout", "{\"refreshToken\":\"refresh-in\"}"));
    }

    private static Stream<RefreshGrantException.Code> terminalGrantCodes() {
        return Stream.of(RefreshGrantException.Code.values());
    }
}
