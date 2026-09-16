package kakeibo.platform.id;

import static org.assertj.core.api.Assertions.assertThat;

import com.github.f4b6a3.uuid.UuidCreator;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class UuidCreatorTest {

  @Test
  void generatesRfcUuidVersion7() {
    UUID value = UuidCreator.getTimeOrderedEpoch();

    assertThat(value.version()).isEqualTo(7);
    assertThat(value.variant()).isEqualTo(2);
  }

  @Test
  void ordersValuesGeneratedWithinTheSameMillisecond() {
    UUID first = UuidCreator.getTimeOrderedEpoch();
    UUID second = UuidCreator.getTimeOrderedEpoch();

    assertThat(first).isLessThan(second);
  }
}
