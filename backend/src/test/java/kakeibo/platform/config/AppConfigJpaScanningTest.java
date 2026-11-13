package kakeibo.platform.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.ZoneOffset;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.Bean;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/** Verifies AppConfig entity and repository package scanning and infrastructure beans. */
class AppConfigJpaScanningTest {

    @Test
    void scansContextsAndPlatformOutboxJpaTypes() {
        assertThat(AppConfig.class.getAnnotation(EntityScan.class).basePackages())
                .containsExactlyInAnyOrder("kakeibo.contexts", "kakeibo.platform.messaging.outbox");
        assertThat(AppConfig.class.getAnnotation(EnableJpaRepositories.class).basePackages())
                .containsExactlyInAnyOrder("kakeibo.contexts", "kakeibo.platform.messaging.outbox");
    }

    @Test
    void exposesUtcClockForConstructorInjectedApplicationServices() throws Exception {
        var clockBeanMethods =
                Arrays.stream(AppConfig.class.getDeclaredMethods())
                        .filter(method -> method.getReturnType().equals(Clock.class))
                        .toList();

        assertThat(clockBeanMethods)
                .singleElement()
                .satisfies(
                        method -> {
                            assertThat(method.isAnnotationPresent(Bean.class)).isTrue();
                            try {
                                assertThat(((Clock) method.invoke(new AppConfig())).getZone())
                                        .isEqualTo(ZoneOffset.UTC);
                            } catch (ReflectiveOperationException exception) {
                                throw new AssertionError(exception);
                            }
                        });
    }
}
