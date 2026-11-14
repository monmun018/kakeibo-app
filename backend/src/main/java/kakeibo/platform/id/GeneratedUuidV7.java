package kakeibo.platform.id;

import static java.lang.annotation.ElementType.FIELD;
import static java.lang.annotation.ElementType.METHOD;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import org.hibernate.annotations.IdGeneratorType;

/**
 * Generates an RFC 9562 UUIDv7 identifier when an entity's {@code @Id} is {@code null} on
 * insert while preserving any pre-assigned identifier (such as backup restore snapshots).
 */
@IdGeneratorType(AssignedOrUuidV7Generator.class)
@Target({METHOD, FIELD})
@Retention(RUNTIME)
public @interface GeneratedUuidV7 {}
