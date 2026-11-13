package kakeibo.platform.id;

import java.util.UUID;
import org.hibernate.id.uuid.UuidVersion7Strategy;
import org.springframework.stereotype.Component;

/**
 * Supplies application-assigned RFC 9562 UUIDv7 identities using Hibernate's built-in UUIDv7
 * generation strategy.
 */
@Component
public final class UuidGenerator {

    /** Generates a time-ordered RFC 9562 UUIDv7 value. */
    public static UUID nextUuid() {
        return UuidVersion7Strategy.INSTANCE.generateUuid(null);
    }

    /** Returns a time-ordered UUIDv7 suitable for an application-owned identity. */
    public UUID generate() {
        return nextUuid();
    }
}
