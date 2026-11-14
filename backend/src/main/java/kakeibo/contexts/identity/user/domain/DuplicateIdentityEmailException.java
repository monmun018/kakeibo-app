package kakeibo.contexts.identity.user.domain;

/** Signals a concurrent or persisted conflict on Identity's unique email invariant. */
public class DuplicateIdentityEmailException extends RuntimeException {

    /** Creates the persistence-neutral duplicate-email domain failure. */
    public DuplicateIdentityEmailException() {
        super("Identity email already exists");
    }
}
