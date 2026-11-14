package kakeibo.contexts.identity.profile.application;

import kakeibo.contexts.identity.user.domain.IdentityUserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Supplies the database-backed Identity health probe. */
@Service
public class IdentityHealthQueryService {

    private final IdentityUserRepository users;

    /** Creates the health query boundary over the Identity user store. */
    public IdentityHealthQueryService(IdentityUserRepository users) {
        this.users = users;
    }

    /** Counts persisted users to prove database connectivity. */
    @Transactional(readOnly = true)
    public long countUsers() {
        return users.countUsers();
    }
}
