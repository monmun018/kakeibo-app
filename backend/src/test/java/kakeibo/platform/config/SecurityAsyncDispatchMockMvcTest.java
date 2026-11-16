package kakeibo.platform.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import kakeibo.platform.security.AccessTokenSessionValidator;
import kakeibo.platform.security.JwtAuthenticationFilter;
import kakeibo.platform.security.JwtService;
import kakeibo.platform.security.UserPrincipal;
import org.junit.jupiter.api.DisplayName;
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
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

/**
 * Regression test verifying that Spring Security allows internal ASYNC dispatches for streaming
 * responses while strictly requiring authentication on initial requests.
 */
@SpringBootTest(
        classes = SecurityAsyncDispatchMockMvcTest.TestApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@AutoConfigureMockMvc
class SecurityAsyncDispatchMockMvcTest {

    private static final UUID USER_ID = UUID.fromString("00000000-0000-7000-8000-000000000001");
    private static final String USER_EMAIL = "user@example.test";

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtService jwtService;

    @Test
    @DisplayName("Authenticated request to streaming endpoint succeeds across async dispatch")
    void authenticatedStreamingRequestSucceedsAcrossAsyncDispatch() throws Exception {
        String token =
                jwtService.generateAccessToken(
                        USER_ID,
                        USER_EMAIL,
                        "USER",
                        UUID.fromString("00000000-0000-7000-8000-000000000099"));

        MvcResult mvcResult =
                mockMvc
                        .perform(
                                get("/test/stream")
                                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                                        .accept(MediaType.TEXT_PLAIN))
                        .andExpect(request().asyncStarted())
                        .andReturn();

        mockMvc
                .perform(asyncDispatch(mvcResult))
                .andExpect(status().isOk())
                .andExpect(content().string("streaming-chunk-data"));
    }

    @Test
    @DisplayName(
            "Unauthenticated request to streaming endpoint is rejected with 401 on initial request")
    void unauthenticatedStreamingRequestIsRejectedImmediately() throws Exception {
        mockMvc.perform(get("/test/stream")).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Streaming request with invalid JWT is rejected with 401 on initial request")
    void invalidTokenStreamingRequestIsRejectedImmediately() throws Exception {
        mockMvc
                .perform(get("/test/stream").header(HttpHeaders.AUTHORIZATION, "Bearer invalid-token"))
                .andExpect(status().isUnauthorized());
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
            final int accessTokenExpSeconds = 3600; // 1 hour token expiration
            final int refreshTokenExpSeconds = 604800; // 7 days token expiration
            return new JwtService(
                    "security-async-test-secret-at-least-32-chars",
                    accessTokenExpSeconds,
                    refreshTokenExpSeconds);
        }

        @Bean
        AccessTokenSessionValidator accessTokenSessionValidator() {
            return (userId, familyId, now) -> true;
        }

        @Bean
        TestStreamingController testStreamingController() {
            return new TestStreamingController();
        }
    }

    /**
     * Test controller providing a secured streaming response endpoint to exercise Spring Security
     * async dispatch.
     */
    @RestController
    static class TestStreamingController {

        /**
         * Streams test chunk data for authenticated users, validating the resolved security principal.
         */
        @GetMapping("/test/stream")
        public ResponseEntity<StreamingResponseBody> stream(
                @AuthenticationPrincipal UserPrincipal principal) {
            assertThat(principal).isNotNull();
            assertThat(principal.id()).isEqualTo(USER_ID);

            StreamingResponseBody body =
                    outputStream -> {
                        outputStream.write("streaming-chunk-data".getBytes(StandardCharsets.UTF_8));
                    };

            return ResponseEntity.ok().contentType(MediaType.TEXT_PLAIN).body(body);
        }
    }
}
