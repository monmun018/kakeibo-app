package kakeibo.contexts.identity.profile.application;

import java.util.UUID;
import kakeibo.contexts.identity.user.domain.IdentityUser;
import kakeibo.contexts.identity.user.domain.IdentityUserRepository;
import kakeibo.sharedkernel.application.NotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Serves the authenticated user's profile read model. */
@Service
public class ProfileQueryService {

    private final IdentityUserRepository users;

    /** Creates the profile query boundary over Identity's internal aggregate repository. */
    public ProfileQueryService(IdentityUserRepository users) {
        this.users = users;
    }

    /** Returns the current profile or the existing not-found failure. */
    @Transactional(readOnly = true)
    public UserProfileResult me(MeQuery query) {
        IdentityUser user =
                users.findById(query.userId()).orElseThrow(() -> new NotFoundException("User not found"));
        return UserProfileResult.from(user);
    }

    /** Identity of the profile requested by the authenticated caller. */
    public record MeQuery(UUID userId) {}
}
