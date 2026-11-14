package kakeibo.contexts.identity.profile.application;

import java.time.OffsetDateTime;
import java.util.UUID;
import kakeibo.contexts.identity.auth.application.PasswordHasher;
import kakeibo.contexts.identity.user.domain.IdentityUser;
import kakeibo.contexts.identity.user.domain.IdentityUserRepository;
import kakeibo.sharedkernel.application.NotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Coordinates profile and password mutations for an authenticated Identity user. */
@Service
public class ProfileCommandService {

    private final IdentityUserRepository users;
    private final PasswordHasher passwordHasher;

    /** Creates the profile mutation boundary with explicit user and password collaborators. */
    public ProfileCommandService(IdentityUserRepository users, PasswordHasher passwordHasher) {
        this.users = users;
        this.passwordHasher = passwordHasher;
    }

    /** Applies the existing optional-name and normalized-currency profile rules. */
    @Transactional
    public UserProfileResult updateProfile(UpdateProfileCommand command) {
        IdentityUser user = findUser(command.userId());
        String nextName = user.name();
        if (command.name() != null) {
            String trimmed = command.name().trim();
            nextName = trimmed.isEmpty() ? null : trimmed;
        }
        String nextBaseCurrency = user.baseCurrency();
        if (command.baseCurrency() != null) {
            String normalized = command.baseCurrency().trim().toUpperCase();
            if (!normalized.isEmpty()) {
                nextBaseCurrency = normalized;
            }
        }
        IdentityUser updated =
                users.save(
                        new IdentityUser(
                                user.id(),
                                user.email(),
                                nextName,
                                user.passwordHash(),
                                user.googleSubject(),
                                user.role(),
                                nextBaseCurrency,
                                user.createdAt(),
                                OffsetDateTime.now()));
        return UserProfileResult.from(updated);
    }

    /** Replaces a password after enforcing the existing local-account credential rule. */
    @Transactional
    public void changePassword(ChangePasswordCommand command) {
        IdentityUser user = findUser(command.userId());
        final int minPasswordLength = 6;
        if (command.newPassword().length() < minPasswordLength) {
            throw new IllegalArgumentException(
                    "New password must be at least " + minPasswordLength + " characters");
        }
        if (user.passwordHash() != null
                && (command.currentPassword() == null
                        || command.currentPassword().isBlank()
                        || !passwordHasher.matches(command.currentPassword(), user.passwordHash()))) {
            throw new IllegalArgumentException("Current password is incorrect");
        }
        users.save(
                new IdentityUser(
                        user.id(),
                        user.email(),
                        user.name(),
                        passwordHasher.hash(command.newPassword()),
                        user.googleSubject(),
                        user.role(),
                        user.baseCurrency(),
                        user.createdAt(),
                        OffsetDateTime.now()));
    }

    /** Resolves the target aggregate or raises the profile workflow's stable not-found failure. */
    private IdentityUser findUser(UUID userId) {
        return users.findById(userId).orElseThrow(() -> new NotFoundException("User not found"));
    }

    /** Mutable profile fields for the authenticated user. */
    public record UpdateProfileCommand(UUID userId, String name, String baseCurrency) {}

    /** Current and replacement password inputs for a profile password change. */
    public record ChangePasswordCommand(UUID userId, String currentPassword, String newPassword) {}
}
