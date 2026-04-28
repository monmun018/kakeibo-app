package com.example.kakeibo.contexts.identity.application;

import com.example.kakeibo.api.error.NotFoundException;
import com.example.kakeibo.contexts.identity.application.port.IdentityUserAccessPort;
import com.example.kakeibo.contexts.identity.application.port.IdentityUserAccessPort.IdentityUser;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserProfileApplicationService {

    private final IdentityUserAccessPort identityUserAccessPort;
    private final PasswordEncoder passwordEncoder;

    public UserProfileApplicationService(IdentityUserAccessPort identityUserAccessPort, PasswordEncoder passwordEncoder) {
        this.identityUserAccessPort = identityUserAccessPort;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional(readOnly = true)
    public UserProfileResult me(MeQuery query) {
        IdentityUser user = identityUserAccessPort.findById(query.userId())
                .orElseThrow(() -> new NotFoundException("User not found"));
        return toResponse(user);
    }

    @Transactional
    public UserProfileResult updateProfile(UpdateProfileCommand command) {
        IdentityUser user = identityUserAccessPort.findById(command.userId())
                .orElseThrow(() -> new NotFoundException("User not found"));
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
        IdentityUser updated = identityUserAccessPort.save(new IdentityUser(
                user.id(),
                user.email(),
                nextName,
                user.passwordHash(),
                user.googleSubject(),
                user.role(),
                nextBaseCurrency,
                user.createdAt(),
                OffsetDateTime.now()));
        return toResponse(updated);
    }

    @Transactional
    public void changePassword(ChangePasswordCommand command) {
        IdentityUser user = identityUserAccessPort.findById(command.userId())
                .orElseThrow(() -> new NotFoundException("User not found"));
        if (command.newPassword().length() < 6) {
            throw new IllegalArgumentException("New password must be at least 6 characters");
        }
        if (user.passwordHash() != null && (command.currentPassword() == null
                || command.currentPassword().isBlank()
                || !passwordEncoder.matches(command.currentPassword(), user.passwordHash()))) {
            throw new IllegalArgumentException("Current password is incorrect");
        }
        identityUserAccessPort.save(new IdentityUser(
                user.id(),
                user.email(),
                user.name(),
                passwordEncoder.encode(command.newPassword()),
                user.googleSubject(),
                user.role(),
                user.baseCurrency(),
                user.createdAt(),
                OffsetDateTime.now()));
    }

    private UserProfileResult toResponse(IdentityUser entity) {
        String baseCurrency = entity.baseCurrency();
        if (baseCurrency == null || baseCurrency.isBlank()) {
            baseCurrency = "VND";
        }
        return new UserProfileResult(
                entity.id(),
                entity.email(),
                entity.name(),
                entity.googleSubject() != null && !entity.googleSubject().isBlank(),
                entity.passwordHash() != null && !entity.passwordHash().isBlank(),
                baseCurrency,
                entity.createdAt(),
                entity.updatedAt());
    }

    public record MeQuery(UUID userId) {
    }

    public record UpdateProfileCommand(UUID userId, String name, String baseCurrency) {
    }

    public record ChangePasswordCommand(UUID userId, String currentPassword, String newPassword) {
    }

    public record UserProfileResult(
            UUID id,
            String email,
            String name,
            boolean googleLinked,
            boolean hasPassword,
            String baseCurrency,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt) {
    }
}
