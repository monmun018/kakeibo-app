package kakeibo.platform.id;

import com.github.f4b6a3.uuid.UuidCreator;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Supplies application-assigned UUIDv7 identities without exposing the generator library. */
@Component
public final class UuidGenerator {

  /** Returns a time-ordered UUIDv7 suitable for an application-owned identity. */
  public UUID generate() {
    return UuidCreator.getTimeOrderedEpoch();
  }
}
