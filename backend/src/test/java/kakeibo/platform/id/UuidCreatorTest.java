package kakeibo.platform.id;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class UuidCreatorTest {

    @Test
    void generatesRfcUuidVersion7() {
        UUID value = UuidGenerator.nextUuid();

        assertThat(value.version()).isEqualTo(7);
        assertThat(value.variant()).isEqualTo(2);
    }

    @Test
    void ordersValuesGeneratedWithinTheSameMillisecond() {
        UuidGenerator generator = new UuidGenerator();
        UUID first = generator.generate();
        UUID second = generator.generate();

        assertThat(first).isLessThan(second);
    }
}
