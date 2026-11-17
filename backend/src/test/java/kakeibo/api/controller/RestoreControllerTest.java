package kakeibo.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import kakeibo.api.contract.export.BackupDtos.CommitRestoreRequest;
import kakeibo.api.contract.export.BackupDtos.RestoreCommitResponse;
import kakeibo.api.contract.export.BackupDtos.RestorePreviewResponse;
import kakeibo.api.contract.export.BackupDtos.RestoreSessionDto;
import kakeibo.contexts.dataportability.backup.application.RestoreCommandService;
import kakeibo.contexts.dataportability.backup.application.RestoreCommandService.RestoreCommitResult;
import kakeibo.contexts.dataportability.backup.application.RestoreCommandService.RestorePreviewResult;
import kakeibo.contexts.dataportability.backup.application.RestoreInvalidArchiveException;
import kakeibo.contexts.dataportability.backup.application.RestoreInvalidArchiveException.InvalidReferenceSample;
import kakeibo.contexts.dataportability.backup.application.RestoreQueryService;
import kakeibo.contexts.dataportability.backup.application.RestoreQueryService.RestoreSessionSummary;
import kakeibo.contexts.dataportability.backup.application.RestoreTargetConflictException;
import kakeibo.contexts.dataportability.backup.domain.RestoreStatus;
import kakeibo.contexts.dataportability.backup.domain.RestoreStrategy;
import kakeibo.platform.security.UserPrincipal;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class RestoreControllerTest {

    private static final UUID USER_ID = UUID.fromString("00000000-0000-7000-8000-000000000701");
    private static final UUID SESSION_ID = UUID.fromString("00000000-0000-7000-8000-000000000702");
    private static final UUID FAMILY_ID = UUID.fromString("00000000-0000-7000-8000-000000000703");

    @Test
    @DisplayName("POST /restore/upload accepts ZIP file and returns preview")
    void shouldUploadAndReturnPreview() throws Exception {
        RestoreCommandService commands = mock(RestoreCommandService.class);
        RestoreQueryService queries = mock(RestoreQueryService.class);
        RestoreController controller = new RestoreController(commands, queries);

        MockMultipartFile file =
                new MockMultipartFile("file", "backup.zip", "application/zip", new byte[] {1, 2, 3});

        RestorePreviewResult preview =
                new RestorePreviewResult(
                        SESSION_ID, "1.0", "2026.08", OffsetDateTime.now(), 2, 5, 100, 2, "sha256");

        when(commands.uploadAndPreview(eq(USER_ID), eq("backup.zip"), any())).thenReturn(preview);

        ResponseEntity<RestorePreviewResponse> response =
                controller.uploadBackupArchive(principal(), file);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().accountCount()).isEqualTo(2);
        assertThat(response.getBody().transactionCount()).isEqualTo(100);
    }

    @Test
    @DisplayName("POST /restore/sessions/{id}/commit executes restoration")
    void shouldCommitRestore() {
        RestoreCommandService commands = mock(RestoreCommandService.class);
        RestoreQueryService queries = mock(RestoreQueryService.class);
        RestoreController controller = new RestoreController(commands, queries);

        RestoreCommitResult result = new RestoreCommitResult(2, 5, 100, 2);
        when(commands.commitRestore(
                        eq(USER_ID),
                        eq(FAMILY_ID),
                        eq(SESSION_ID),
                        eq(RestoreStrategy.CLEAN_RESTORE),
                        eq("proof-1"),
                        any()))
                .thenReturn(result);

        ResponseEntity<RestoreCommitResponse> response =
                controller.commitRestore(
                        principal(),
                        SESSION_ID,
                        new CommitRestoreRequest(RestoreStrategy.CLEAN_RESTORE),
                        "proof-1",
                        new MockHttpServletRequest());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().accountsRestored()).isEqualTo(2);
        assertThat(response.getBody().transactionsRestored()).isEqualTo(100);
    }

    @Test
    @DisplayName("GET /restore/sessions/{id} returns session details")
    void shouldGetSessionDetails() {
        RestoreCommandService commands = mock(RestoreCommandService.class);
        RestoreQueryService queries = mock(RestoreQueryService.class);
        RestoreController controller = new RestoreController(commands, queries);

        RestoreSessionSummary summary =
                new RestoreSessionSummary(
                        SESSION_ID,
                        RestoreStrategy.CLEAN_RESTORE,
                        RestoreStatus.COMMITTED,
                        "{}",
                        "{}",
                        null,
                        OffsetDateTime.now(),
                        OffsetDateTime.now());

        when(queries.getSession(USER_ID, SESSION_ID)).thenReturn(Optional.of(summary));

        ResponseEntity<RestoreSessionDto> response = controller.getSession(principal(), SESSION_ID);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().status()).isEqualTo(RestoreStatus.COMMITTED);
    }

    @Test
    @DisplayName("GET /restore/history returns list of user restore sessions")
    void shouldListHistory() {
        RestoreCommandService commands = mock(RestoreCommandService.class);
        RestoreQueryService queries = mock(RestoreQueryService.class);
        RestoreController controller = new RestoreController(commands, queries);

        RestoreSessionSummary summary =
                new RestoreSessionSummary(
                        SESSION_ID,
                        RestoreStrategy.CLEAN_RESTORE,
                        RestoreStatus.COMMITTED,
                        "{}",
                        "{}",
                        null,
                        OffsetDateTime.now(),
                        OffsetDateTime.now());

        when(queries.listHistory(USER_ID, 10)).thenReturn(List.of(summary));

        ResponseEntity<List<RestoreSessionDto>> response = controller.listHistory(principal(), 10);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).hasSize(1);
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName(
            "POST /restore/upload returns 400 RESTORE_INVALID_ACCOUNT_REFERENCE with structured samples")
    void shouldReturn400WhenUploadContainsInvalidAccountReferences() throws Exception {
        RestoreCommandService commands = mock(RestoreCommandService.class);
        RestoreQueryService queries = mock(RestoreQueryService.class);
        MockMvc mockMvc = buildMockMvc(commands, queries);
        UUID badTxnId = UUID.randomUUID();

        when(commands.uploadAndPreview(eq(USER_ID), eq("bad.zip"), any()))
                .thenThrow(
                        new RestoreInvalidArchiveException(
                                RestoreInvalidArchiveException.CODE_INVALID_ACCOUNT_REFERENCE,
                                "Backup archive contains 1 invalid account reference error(s)",
                                1,
                                List.of(
                                        new InvalidReferenceSample(
                                                badTxnId,
                                                "transactions[0]",
                                                "accountId",
                                                "ACCOUNT_NOT_IN_ARCHIVE"))));

        MockMultipartFile file =
                new MockMultipartFile("file", "bad.zip", "application/zip", new byte[] {1, 2, 3});

        mockMvc.perform(multipart("/restore/upload").file(file))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("RESTORE_INVALID_ACCOUNT_REFERENCE"))
                .andExpect(jsonPath("$.error.details.errorCount").value(1))
                .andExpect(
                        jsonPath("$.error.details.samples[0].transactionId")
                                .value(badTxnId.toString()))
                .andExpect(jsonPath("$.error.details.samples[0].field").value("accountId"))
                .andExpect(
                        jsonPath("$.error.details.samples[0].reason").value("ACCOUNT_NOT_IN_ARCHIVE"));
    }

    @Test
    @DisplayName(
            "POST /restore/sessions/{id}/commit returns 409 RESTORE_DEPENDENCIES_BLOCK_CLEAN with suggestedStrategy")
    void shouldReturn409WhenCleanRestoreBlockedByTargetDependencies() throws Exception {
        RestoreCommandService commands = mock(RestoreCommandService.class);
        RestoreQueryService queries = mock(RestoreQueryService.class);
        MockMvc mockMvc = buildMockMvc(commands, queries);

        when(commands.commitRestore(
                        eq(USER_ID),
                        eq(FAMILY_ID),
                        eq(SESSION_ID),
                        eq(RestoreStrategy.CLEAN_RESTORE),
                        eq("proof-1"),
                        any()))
                .thenThrow(
                        new RestoreTargetConflictException(
                                RestoreTargetConflictException.CODE_DEPENDENCIES_BLOCK_CLEAN,
                                "Clean restore blocked",
                                Map.of(
                                        "dependencies",
                                        List.of("receipt_postings"),
                                        "suggestedStrategy",
                                        "MERGE")));

        mockMvc.perform(
                        post("/restore/sessions/{sessionId}/commit", SESSION_ID)
                                .header("X-Reauth-Proof", "proof-1")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"strategy\":\"CLEAN_RESTORE\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("RESTORE_DEPENDENCIES_BLOCK_CLEAN"))
                .andExpect(jsonPath("$.error.details.dependencies[0]").value("receipt_postings"))
                .andExpect(jsonPath("$.error.details.suggestedStrategy").value("MERGE"));
    }

    private MockMvc buildMockMvc(RestoreCommandService commands, RestoreQueryService queries) {
        UserPrincipal principal = principal();
        SecurityContextHolder.getContext()
                .setAuthentication(
                        new UsernamePasswordAuthenticationToken(principal, null, List.of()));
        return MockMvcBuilders.standaloneSetup(new RestoreController(commands, queries))
                .setControllerAdvice(new GlobalExceptionHandler())
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
                .build();
    }

    private UserPrincipal principal() {
        return new UserPrincipal(USER_ID, "user@example.com", "ROLE_USER", FAMILY_ID);
    }
}
