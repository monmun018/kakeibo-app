package kakeibo.platform.persistence;

import com.github.f4b6a3.uuid.UuidCreator;
import java.util.EnumSet;
import java.util.UUID;
import org.hibernate.engine.spi.SharedSessionContractImplementor;
import org.hibernate.generator.BeforeExecutionGenerator;
import org.hibernate.generator.EventType;

/** Hybrid identity policy preserving backup referential integrity and normal UUIDv7 allocation. */
public class AssignedUuidV7Generator implements BeforeExecutionGenerator {
  @Override
  public EnumSet<EventType> getEventTypes() {
    return EnumSet.of(EventType.INSERT);
  }

  @Override
  public boolean allowAssignedIdentifiers() {
    return true;
  }

  @Override
  public Class<?> getGeneratedType() {
    return UUID.class;
  }

  @Override
  public Object generate(
      SharedSessionContractImplementor session,
      Object owner,
      Object currentValue,
      EventType eventType) {
    return currentValue == null ? UuidCreator.getTimeOrderedEpoch() : currentValue;
  }
}
