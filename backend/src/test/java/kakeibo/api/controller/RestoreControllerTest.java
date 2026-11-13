package kakeibo.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.api.contract.export.BackupDtos.CommitRestoreRequest;
import kakeibo.api.contract.export.BackupDtos.RestoreCommitResponse;
import kakeibo.api.contract.export.BackupDtos.RestorePreviewResponse;
import kakeibo.api.contract.export.BackupDtos.RestoreSessionDto;
import kakeibo.contexts.dataportability.backup.application.RestoreCommandService;
import kakeibo.contexts.dataportability.backup.application.RestoreCommandService.RestoreCommitResult;
import kakeibo.contexts.dataportability.backup.application.RestoreCommandService.RestorePreviewResult;
import kakeibo.contexts.dataportability.backup.application.RestoreQueryService;
import kakeibo.contexts.dataportability.backup.application.RestoreQueryService.RestoreSessionSummary;
import kakeibo.contexts.dataportability.backup.domain.RestoreStatus;
import kakeibo.contexts.dataportability.backup.domain.RestoreStrategy;
import kakeibo.platform.security.UserPrincipal;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockMultipartFile;

class RestoreControllerTest {

    private static final UUID USER_ID = UUID.fromString("00000000-0000-7000-8000-000000000701");
    private static final UUID SESSION_ID = UUID.fromString("00000000-0000-7000-8000-000000000702");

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
        when(commands.commitRestore(USER_ID, SESSION_ID, RestoreStrategy.CLEAN_RESTORE))
                .thenReturn(result);

        ResponseEntity<RestoreCommitResponse> response =
                controller.commitRestore(
                        principal(), SESSION_ID, new CommitRestoreRequest(RestoreStrategy.CLEAN_RESTORE));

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

    private UserPrincipal principal() {
        return new UserPrincipal(USER_ID, "user@example.com", "ROLE_USER");
    }
}
