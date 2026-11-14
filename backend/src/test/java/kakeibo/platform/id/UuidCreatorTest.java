package kakeibo.platform.id;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class UuidCreatorTest {

    private static final int EXPECTED_UUID_VERSION = 7;
    private static final int EXPECTED_UUID_VARIANT = 2;

    @Test
    void generatesRfcUuidVersion7() {
        UUID value = UuidGenerator.nextUuid();

        assertThat(value.version()).isEqualTo(EXPECTED_UUID_VERSION);
        assertThat(value.variant()).isEqualTo(EXPECTED_UUID_VARIANT);
    }

    @Test
    void ordersValuesGeneratedWithinTheSameMillisecond() {
        UuidGenerator generator = new UuidGenerator();
        UUID first = generator.generate();
        UUID second = generator.generate();

        assertThat(first).isLessThan(second);
    }
}
