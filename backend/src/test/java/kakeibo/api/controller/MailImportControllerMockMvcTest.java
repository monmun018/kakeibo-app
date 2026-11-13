package kakeibo.api.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;
import kakeibo.contexts.imports.mail.application.MailCandidateCommandService;
import kakeibo.contexts.imports.mail.application.MailConnectionCommandService;
import kakeibo.contexts.imports.mail.application.MailImportQueryService;
import kakeibo.contexts.imports.mail.application.MailRunCommandService;
import kakeibo.platform.security.UserPrincipal;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Verifies Mail Import's real MVC binding, validation and authenticated mutation contracts. */
class MailImportControllerMockMvcTest {
    private static final UUID USER_ID = UUID.fromString("10000000-0000-0000-0000-000000000001");
    private static final UUID OTHER_USER_ID = UUID.fromString("20000000-0000-0000-0000-000000000002");
    private static final UUID CANDIDATE_ID = UUID.fromString("30000000-0000-0000-0000-000000000003");

    private MailCandidateCommandService candidates;
    private MailRunCommandService runs;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        MailConnectionCommandService connections = mock(MailConnectionCommandService.class);
        candidates = mock(MailCandidateCommandService.class);
        runs = mock(MailRunCommandService.class);
        MailImportQueryService queries = mock(MailImportQueryService.class);
        mockMvc =
                MockMvcBuilders.standaloneSetup(
                                new MailImportController(connections, runs, candidates, queries))
                        .setControllerAdvice(new GlobalExceptionHandler())
                        .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
                        .build();
    }

    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void rejectsBulkActionWithMissingNestedCandidateIdBeforeService() throws Exception {
        authenticate(USER_ID);

        mockMvc
                .perform(
                        post("/mail-import/candidates/bulk-defer")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"actions\":[{\"expectedVersion\":0}]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));

        verifyNoInteractions(candidates);
    }

    @Test
    void rejectsBulkActionWithMissingNestedVersionBeforeService() throws Exception {
        authenticate(USER_ID);

        mockMvc
                .perform(
                        post("/mail-import/candidates/bulk-confirm")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"actions\":[{\"candidateId\":\"" + CANDIDATE_ID + "\"}]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));

        verifyNoInteractions(candidates);
    }

    @Test
    void bulkConfirmAcceptsOptionalAccountIdAndCategoryId() throws Exception {
        authenticate(USER_ID);
        UUID accountId = UUID.randomUUID();
        UUID categoryId = UUID.randomUUID();
        when(candidates.bulkConfirm(eq(USER_ID), any(), eq(accountId), eq(categoryId)))
                .thenReturn(
                        new MailCandidateCommandService.BulkCandidateActionResult(
                                List.of(
                                        new MailCandidateCommandService.BulkCandidateOutcome(
                                                CANDIDATE_ID, "SUCCEEDED", 2L))));

        mockMvc
                .perform(
                        post("/mail-import/candidates/bulk-confirm")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        """
                                        {
                                            "actions": [{"candidateId": "%s", "expectedVersion": 1}],
                                            "accountId": "%s",
                                            "categoryId": "%s"
                                        }
                                        """
                                                .formatted(CANDIDATE_ID, accountId, categoryId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outcomes[0].candidateId").value(CANDIDATE_ID.toString()))
                .andExpect(jsonPath("$.outcomes[0].status").value("SUCCEEDED"))
                .andExpect(jsonPath("$.outcomes[0].version").value(2));

        verify(candidates).bulkConfirm(eq(USER_ID), any(), eq(accountId), eq(categoryId));
    }

    @Test
    void rejectsNonPositivePatchAmountBeforeCandidateReviewService() throws Exception {
        authenticate(USER_ID);

        mockMvc
                .perform(
                        patch("/mail-import/candidates/{candidateId}", CANDIDATE_ID)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        """
                                        {"expectedVersion":2,"amount":0,"transactionDate":"2026-08-09","merchant":"Mercari","accountId":"%s"}
                                        """
                                                .formatted(UUID.randomUUID())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));

        verifyNoInteractions(candidates);
    }

    @Test
    void patchUsesAuthenticatedOwnerAndExpectedVersion() throws Exception {
        authenticate(USER_ID);
        when(candidates.update(eq(USER_ID), eq(CANDIDATE_ID), eq(2L), any()))
                .thenReturn(
                        new MailCandidateCommandService.CandidateActionResult(
                                CANDIDATE_ID, "PENDING_REVIEW", 3));

        mockMvc
                .perform(
                        patch("/mail-import/candidates/{candidateId}", CANDIDATE_ID)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        """
                                        {"expectedVersion":2,"amount":1800,"transactionDate":"2026-08-09","merchant":"Mercari","accountId":"%s"}
                                        """
                                                .formatted(UUID.randomUUID())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(3));

        verify(candidates).update(eq(USER_ID), eq(CANDIDATE_ID), eq(2L), any());
    }

    @Test
    void confirmUsesAuthenticatedOwnerExpectedVersionAndReviewSnapshot() throws Exception {
        authenticate(USER_ID);
        when(candidates.confirm(eq(USER_ID), eq(CANDIDATE_ID), eq(2L), any()))
                .thenReturn(
                        new MailCandidateCommandService.CandidateActionResult(CANDIDATE_ID, "CONFIRMED", 3));

        mockMvc
                .perform(
                        post("/mail-import/candidates/{candidateId}/confirm", CANDIDATE_ID)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        """
                                        {"expectedVersion":2,"amount":1800,"transactionDate":"2026-08-09","merchant":"Mercari","accountId":"%s"}
                                        """
                                                .formatted(UUID.randomUUID())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.candidateId").value(CANDIDATE_ID.toString()))
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.version").value(3));

        verify(candidates).confirm(eq(USER_ID), eq(CANDIDATE_ID), eq(2L), any());
    }

    @Test
    void rejectsNonPositiveConfirmAmountBeforeCandidateReviewService() throws Exception {
        authenticate(USER_ID);

        mockMvc
                .perform(
                        post("/mail-import/candidates/{candidateId}/confirm", CANDIDATE_ID)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        """
                                        {"expectedVersion":2,"amount":0,"transactionDate":"2026-08-09","merchant":"Mercari","accountId":"%s"}
                                        """
                                                .formatted(UUID.randomUUID())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));

        verifyNoInteractions(candidates);
    }

    @Test
    void rejectsConfirmWithBlankMerchantBeforeCandidateReviewService() throws Exception {
        authenticate(USER_ID);

        mockMvc
                .perform(
                        post("/mail-import/candidates/{candidateId}/confirm", CANDIDATE_ID)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        """
                                        {"expectedVersion":2,"amount":1800,"transactionDate":"2026-08-09","merchant":"","accountId":"%s"}
                                        """
                                                .formatted(UUID.randomUUID())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));

        verifyNoInteractions(candidates);
    }

    @Test
    void rejectsConfirmWithMissingAccountIdBeforeCandidateReviewService() throws Exception {
        authenticate(USER_ID);

        mockMvc
                .perform(
                        post("/mail-import/candidates/{candidateId}/confirm", CANDIDATE_ID)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        """
                                        {"expectedVersion":2,"amount":1800,"transactionDate":"2026-08-09","merchant":"Mercari"}
                                        """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));

        verifyNoInteractions(candidates);
    }

    @Test
    void rejectsConfirmWithMissingExpectedVersionBeforeCandidateReviewService() throws Exception {
        authenticate(USER_ID);

        mockMvc
                .perform(
                        post("/mail-import/candidates/{candidateId}/confirm", CANDIDATE_ID)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        """
                                        {"amount":1800,"transactionDate":"2026-08-09","merchant":"Mercari","accountId":"%s"}
                                        """
                                                .formatted(UUID.randomUUID())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));

        verifyNoInteractions(candidates);
    }

    @Test
    void mutationUsesAuthenticatedOwnerInsteadOfAnotherUsersId() throws Exception {
        authenticate(OTHER_USER_ID);
        when(candidates.defer(eq(OTHER_USER_ID), eq(CANDIDATE_ID), eq(4L)))
                .thenReturn(
                        new MailCandidateCommandService.CandidateActionResult(CANDIDATE_ID, "DEFERRED", 5));

        mockMvc
                .perform(
                        post("/mail-import/candidates/{candidateId}/defer", CANDIDATE_ID)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"expectedVersion\":4}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DEFERRED"));

        verify(candidates).defer(OTHER_USER_ID, CANDIDATE_ID, 4L);
    }

    @Test
    void createsOnlyAllowedRunRanges() throws Exception {
        authenticate(USER_ID);
        when(runs.createOrReuseRun(eq(USER_ID), any()))
                .thenReturn(new MailRunCommandService.CreateRunResult(UUID.randomUUID(), false));

        for (String range : new String[] {"2w", "1m", "3m"}) {
            mockMvc
                    .perform(
                            post("/mail-import/runs")
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"range\":\"" + range + "\"}"))
                    .andExpect(status().isAccepted());
        }

        mockMvc
                .perform(
                        post("/mail-import/runs")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"range\":\"2m\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("BAD_REQUEST"));
    }

    private void authenticate(UUID userId) {
        UserPrincipal principal = new UserPrincipal(userId, "user@example.test", "USER");
        SecurityContextHolder.getContext()
                .setAuthentication(new UsernamePasswordAuthenticationToken(principal, null));
    }
}
