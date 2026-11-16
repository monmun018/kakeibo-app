package kakeibo.api.controller;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import kakeibo.contexts.imports.mail.application.MailCandidateCommandService;
import kakeibo.contexts.imports.mail.application.MailConnectionCommandService;
import kakeibo.contexts.imports.mail.application.MailImportQueryService;
import kakeibo.contexts.imports.mail.application.MailRunCommandService;
import kakeibo.platform.config.SecurityConfig;
import kakeibo.platform.security.AccessTokenSessionValidator;
import kakeibo.platform.security.JwtAuthenticationFilter;
import kakeibo.platform.security.JwtService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.amqp.autoconfigure.RabbitAutoConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Verifies that normal Mail Import mutations use the configured JWT security chain. */
@SpringBootTest(
        classes = MailImportControllerSecurityMockMvcTest.TestApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@AutoConfigureMockMvc
class MailImportControllerSecurityMockMvcTest {
    private static final UUID USER_ID = UUID.fromString("10000000-0000-0000-0000-000000000001");
    private static final UUID CANDIDATE_ID = UUID.fromString("30000000-0000-0000-0000-000000000003");

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtService jwtService;
    @Autowired private MailCandidateCommandService candidates;

    @Test
    void exposesOpenApiDocumentForClientGeneration() throws Exception {
        mockMvc.perform(get("/v3/api-docs")).andExpect(status().isOk());
    }

    @Test
    void rejectsUnauthenticatedCandidatePatchBeforeCandidateService() throws Exception {
        mockMvc.perform(validPatch()).andExpect(status().isUnauthorized());

        verifyNoInteractions(candidates);
    }

    @Test
    void derivesCandidateOwnerFromAuthenticatedJwtSubject() throws Exception {
        when(candidates.update(eq(USER_ID), eq(CANDIDATE_ID), eq(2L), any()))
                .thenReturn(
                        new MailCandidateCommandService.CandidateActionResult(
                                CANDIDATE_ID, "PENDING_REVIEW", 3));

        mockMvc
                .perform(
                        validPatch()
                                .header(
                                        HttpHeaders.AUTHORIZATION,
                                        "Bearer "
                                                + jwtService.generateAccessToken(
                                                        USER_ID,
                                                        "user@example.test",
                                                        "USER",
                                                        UUID.fromString(
                                                                "20000000-0000-0000-0000-000000000002"))))
                .andExpect(status().isOk());

        verify(candidates).update(eq(USER_ID), eq(CANDIDATE_ID), eq(2L), any());
    }

    private MockHttpServletRequestBuilder validPatch() {
        return patch("/mail-import/candidates/{candidateId}", CANDIDATE_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                        """
                        {"expectedVersion":2,"amount":1800,"transactionDate":"2026-08-09","merchant":"Mercari","accountId":"%s"}
                        """
                                .formatted(UUID.randomUUID()));
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration(
            exclude = {
                DataSourceAutoConfiguration.class,
                HibernateJpaAutoConfiguration.class,
                FlywayAutoConfiguration.class,
                RabbitAutoConfiguration.class
            })
    @Import({SecurityConfig.class, JwtAuthenticationFilter.class})
    static class TestApplication {

        @Bean
        JwtService jwtService() {
            return new JwtService("mail-import-security-test-secret", 3600, 604800);
        }

        @Bean
        AccessTokenSessionValidator accessTokenSessionValidator() {
            return (userId, familyId, now) -> true;
        }

        @Bean
        MailConnectionCommandService mailImportConnectionService() {
            return mock(MailConnectionCommandService.class);
        }

        @Bean
        MailRunCommandService mailImportRunService() {
            return mock(MailRunCommandService.class);
        }

        @Bean
        MailCandidateCommandService mailImportCandidateService() {
            return mock(MailCandidateCommandService.class);
        }

        @Bean
        MailImportQueryService mailImportQueryService() {
            return mock(MailImportQueryService.class);
        }

        @Bean
        MailImportController mailImportController(
                MailConnectionCommandService connections,
                MailRunCommandService runs,
                MailCandidateCommandService candidates,
                MailImportQueryService queries) {
            return new MailImportController(connections, runs, candidates, queries);
        }
    }
}
