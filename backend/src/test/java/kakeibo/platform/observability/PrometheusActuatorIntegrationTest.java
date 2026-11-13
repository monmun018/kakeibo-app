package kakeibo.platform.observability;

import static org.assertj.core.api.Assertions.assertThat;

import kakeibo.platform.config.SecurityConfig;
import kakeibo.platform.security.JwtAuthenticationFilter;
import kakeibo.platform.security.JwtService;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.amqp.autoconfigure.RabbitAutoConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.micrometer.metrics.test.autoconfigure.AutoConfigureMetrics;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@SpringBootTest(
        classes = PrometheusActuatorIntegrationTest.TestApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMetrics
@AutoConfigureTestRestTemplate
class PrometheusActuatorIntegrationTest {

    @Autowired private TestRestTemplate restTemplate;

    @Test
    void exposesPrometheusHistogramWithoutOpeningProtectedRoutes() {
        ResponseEntity<String> probe = restTemplate.getForEntity("/health/probe", String.class);
        assertThat(probe.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<String> protectedResponse =
                restTemplate.getForEntity("/protected", String.class);
        assertThat(protectedResponse.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        ResponseEntity<String> metrics =
                restTemplate.getForEntity("/actuator/prometheus", String.class);
        assertThat(metrics.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(metrics.getBody()).contains("http_server_requests_seconds_bucket");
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
            return Mockito.mock(JwtService.class);
        }

        @RestController
        static class ProbeController {
            @GetMapping("/health/probe")
            String healthProbe() {
                return "ok";
            }
        }
    }
}
