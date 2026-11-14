package kakeibo.api.controller;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;
import kakeibo.api.contract.mailimport.MailImportDtos;
import kakeibo.api.contract.mailimport.MailImportDtos.BulkCandidateAction;
import kakeibo.api.contract.mailimport.MailImportDtos.BulkCandidateRequest;
import kakeibo.api.contract.mailimport.MailImportDtos.CandidateReviewRequest;
import kakeibo.api.contract.mailimport.MailImportDtos.UpdateDefaultAccountRequest;
import kakeibo.contexts.imports.mail.application.MailCandidateCommandService;
import kakeibo.contexts.imports.mail.application.MailConnectionCommandService;
import kakeibo.contexts.imports.mail.application.MailImportQueryService;
import kakeibo.contexts.imports.mail.application.MailRunCommandService;
import kakeibo.contexts.imports.mail.application.port.CandidatePage;
import kakeibo.contexts.imports.mail.application.port.CandidateReviewUpdate;
import kakeibo.contexts.imports.mail.application.port.CandidateSort;
import kakeibo.contexts.imports.mail.application.port.CandidateView;
import kakeibo.contexts.imports.mail.application.port.ConnectionView;
import kakeibo.contexts.imports.mail.domain.candidate.CandidateStatus;
import kakeibo.contexts.imports.mail.domain.connection.ConnectionStatus;
import kakeibo.platform.security.UserPrincipal;
import kakeibo.sharedkernel.application.NotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Verifies normal authenticated Mail Import API mapping and boundary validation. */
class MailImportControllerTest {
    private static final UUID USER_ID = UUID.fromString("10000000-0000-0000-0000-000000000001");
    private static final UUID OTHER_USER_ID = UUID.fromString("20000000-0000-0000-0000-000000000002");
    private static final UUID CANDIDATE_ID = UUID.fromString("30000000-0000-0000-0000-000000000003");

    private MailRunCommandService runs;
    private MailCandidateCommandService candidates;
    private MailConnectionCommandService connections;
    private MailImportQueryService queries;
    private MailImportController controller;

    @BeforeEach
    void setUp() {
        connections = mock(MailConnectionCommandService.class);
        runs = mock(MailRunCommandService.class);
        candidates = mock(MailCandidateCommandService.class);
        queries = mock(MailImportQueryService.class);
        controller = new MailImportController(connections, runs, candidates, queries);
    }

    @Test
    void rejectsRangeOutsideStableImportWindow() {
        assertThatThrownBy(
                        () ->
                                controller.createRun(
                                        user(),
                                        new MailImportDtos.CreateRunRequest("4m")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void listsOnlyPrincipalOwnedCandidatesWithOpaqueCursor() {
        CandidateView view =
                new CandidateView(
                        CANDIDATE_ID,
                        CandidateStatus.PENDING_REVIEW,
                        3,
                        new BigDecimal("1200"),
                        LocalDate.parse("2026-08-01"),
                        "Mercari",
                        null,
                        null,
                        "note");
        when(queries.findCandidates(
                        eq(USER_ID),
                        eq(CandidateStatus.PENDING_REVIEW),
                        any(),
                        eq(20),
                        eq(CandidateSort.TRANSACTION_DATE_DESC)))
                .thenReturn(new CandidatePage(List.of(view), null, 1));

        var response =
                controller.listCandidates(user(), "PENDING_REVIEW", "transactionDate,desc", 20, null);

        assertThat(response.items())
                .singleElement()
                .extracting(item -> item.id())
                .isEqualTo(CANDIDATE_ID);
        verify(queries)
                .findCandidates(
                        eq(USER_ID),
                        eq(CandidateStatus.PENDING_REVIEW),
                        any(),
                        eq(20),
                        eq(CandidateSort.TRANSACTION_DATE_DESC));
    }

    @Test
    void candidateReadUsesPrincipalInsteadOfClientSuppliedUser() {
        when(queries.findCandidate(USER_ID, CANDIDATE_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> controller.candidate(user(), CANDIDATE_ID))
                .isInstanceOf(NotFoundException.class);
        verify(queries).findCandidate(USER_ID, CANDIDATE_ID);
    }

    @Test
    void patchPassesExpectedVersionAndReviewFieldsToOwnedCandidate() {
        CandidateReviewRequest request =
                new CandidateReviewRequest(
                        7L, new BigDecimal("1800"), LocalDate.parse("2026-08-02"), "Store", null, null, "memo");
        when(candidates.update(eq(USER_ID), eq(CANDIDATE_ID), eq(7L), any()))
                .thenReturn(
                        new MailCandidateCommandService.CandidateActionResult(
                                CANDIDATE_ID, "PENDING_REVIEW", 8));

        var response = controller.updateCandidate(user(), CANDIDATE_ID, request);

        assertThat(response.version()).isEqualTo(8);
        verify(candidates).update(eq(USER_ID), eq(CANDIDATE_ID), eq(7L), any());
    }

    @Test
    void confirmPassesExpectedVersionAndReviewSnapshotToCandidateService() {
        UUID accountId = UUID.fromString("50000000-0000-0000-0000-000000000005");
        UUID categoryId = UUID.fromString("60000000-0000-0000-0000-000000000006");
        CandidateReviewRequest request =
                new CandidateReviewRequest(
                        3L,
                        new BigDecimal("2500"),
                        LocalDate.parse("2026-08-10"),
                        "Mercari",
                        accountId,
                        categoryId,
                        "memo");
        when(candidates.confirm(
                        eq(USER_ID),
                        eq(CANDIDATE_ID),
                        eq(3L),
                        eq(
                                new CandidateReviewUpdate(
                                        new BigDecimal("2500"),
                                        LocalDate.parse("2026-08-10"),
                                        "Mercari",
                                        accountId,
                                        categoryId,
                                        "memo"))))
                .thenReturn(
                        new MailCandidateCommandService.CandidateActionResult(CANDIDATE_ID, "CONFIRMED", 4L));

        var response = controller.confirm(user(), CANDIDATE_ID, request);

        assertThat(response.candidateId()).isEqualTo(CANDIDATE_ID);
        assertThat(response.status()).isEqualTo("CONFIRMED");
        assertThat(response.version()).isEqualTo(4L);
        verify(candidates)
                .confirm(
                        eq(USER_ID),
                        eq(CANDIDATE_ID),
                        eq(3L),
                        eq(
                                new CandidateReviewUpdate(
                                        new BigDecimal("2500"),
                                        LocalDate.parse("2026-08-10"),
                                        "Mercari",
                                        accountId,
                                        categoryId,
                                        "memo")));
    }

    @Test
    void updatesDefaultAccountThroughAuthenticatedMailImportBoundary() {
        UUID accountId = UUID.fromString("70000000-0000-0000-0000-000000000007");
        when(connections.updateDefaultAccount(USER_ID, accountId))
                .thenReturn(
                        new ConnectionView(
                                UUID.fromString("80000000-0000-0000-0000-000000000008"),
                                "mail-import+ABC@example.invalid",
                                ConnectionStatus.ACTIVE,
                                accountId));

        var response =
                controller.updateDefaultAccount(user(), new UpdateDefaultAccountRequest(accountId));

        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().defaultAccountId()).isEqualTo(accountId);
        verify(connections).updateDefaultAccount(USER_ID, accountId);
    }

    @Test
    void rejectsMoreThanFiftyExplicitBulkIdsBeforeService() {
        List<BulkCandidateAction> actions =
                IntStream.range(0, 51)
                        .mapToObj(index -> new BulkCandidateAction(UUID.randomUUID(), 0L))
                        .toList();

        assertThatThrownBy(() -> controller.bulkDefer(user(), new BulkCandidateRequest(actions)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("MAIL_IMPORT_LIMIT_EXCEEDED");
    }

    @Test
    void bulkDeferReturnsOrderedPartialOutcomes() {
        UUID secondId = UUID.fromString("40000000-0000-0000-0000-000000000004");
        BulkCandidateRequest request =
                new BulkCandidateRequest(
                        List.of(
                                new BulkCandidateAction(CANDIDATE_ID, 2L), new BulkCandidateAction(secondId, 4L)));
        when(candidates.bulkDefer(eq(USER_ID), any()))
                .thenReturn(
                        new MailCandidateCommandService.BulkCandidateActionResult(
                                List.of(
                                        new MailCandidateCommandService.BulkCandidateOutcome(
                                                CANDIDATE_ID, "SUCCEEDED", 3L),
                                        new MailCandidateCommandService.BulkCandidateOutcome(
                                                secondId, "VERSION_CONFLICT", null))));

        var response = controller.bulkDefer(user(), request);

        assertThat(response.outcomes())
                .extracting(outcome -> outcome.candidateId())
                .containsExactly(CANDIDATE_ID, secondId);
        assertThat(response.outcomes().get(1).status()).isEqualTo("VERSION_CONFLICT");
    }

    private UserPrincipal user() {
        return new UserPrincipal(USER_ID, "user@example.test", "USER");
    }
}
