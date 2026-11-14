package kakeibo.platform.id;

import java.util.EnumSet;
import org.hibernate.engine.spi.SharedSessionContractImplementor;
import org.hibernate.generator.BeforeExecutionGenerator;
import org.hibernate.generator.EventType;
import org.hibernate.generator.EventTypeSets;

/**
 * Hibernate identifier generator that preserves caller-assigned UUIDs (used by restore flows) and
 * generates a new UUIDv7 value only when the entity identifier is {@code null}.
 */
public class AssignedOrUuidV7Generator implements BeforeExecutionGenerator {

    @Override
    public EnumSet<EventType> getEventTypes() {
        return EventTypeSets.INSERT_ONLY;
    }

    @Override
    public boolean allowAssignedIdentifiers() {
        return true;
    }

    @Override
    public Object generate(
            SharedSessionContractImplementor session,
            Object owner,
            Object currentValue,
            EventType eventType) {
        return currentValue != null ? currentValue : UuidGenerator.nextUuid();
    }
}
