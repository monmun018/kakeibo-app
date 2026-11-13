package kakeibo.platform.observability;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Marks a service method with a logical mutation action name for Micrometer metrics recording. */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface MutationAction {
    /** Logical mutation action name recorded as a stable metric tag value. */
    String value();
}
