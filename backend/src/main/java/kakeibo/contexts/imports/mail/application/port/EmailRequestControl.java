package kakeibo.contexts.imports.mail.application.port;

import java.time.OffsetDateTime;
import java.util.Objects;
import java.util.function.BooleanSupplier;

/** Per-slice deadline and lease callback checked before each serialized mailbox request. */
public record EmailRequestControl(OffsetDateTime deadline, BooleanSupplier beforeRequest) {
    public EmailRequestControl {
        Objects.requireNonNull(deadline, "deadline is required");
        Objects.requireNonNull(beforeRequest, "beforeRequest is required");
    }

    /** Returns whether the worker still owns enough authority to start another request. */
    public boolean mayStartRequest() {
        return beforeRequest.getAsBoolean();
    }
}
