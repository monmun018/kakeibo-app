package com.example.kakeibo.contexts.identity.infrastructure.external;

import com.example.kakeibo.contexts.identity.application.port.IdentityUserAccessPort;
import com.example.kakeibo.contexts.identity.infrastructure.persistence.UserEntity;
import com.example.kakeibo.contexts.identity.infrastructure.persistence.UserRepository;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class PersistenceIdentityUserAdapter implements IdentityUserAccessPort {

    private final UserRepository userRepository;

    public PersistenceIdentityUserAdapter(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Override
    public Optional<IdentityUser> findByEmail(String email) {
        return userRepository.findByEmail(email).map(this::toIdentityUser);
    }

    @Override
    public Optional<IdentityUser> findByGoogleSubject(String googleSubject) {
        return userRepository.findByGoogleSubject(googleSubject).map(this::toIdentityUser);
    }

    @Override
    public Optional<IdentityUser> findById(UUID userId) {
        return userRepository.findById(userId).map(this::toIdentityUser);
    }

    @Override
    public IdentityUser save(IdentityUser user) {
        UserEntity entity = user.id() != null
                ? userRepository.findById(user.id()).orElseGet(UserEntity::new)
                : new UserEntity();
        entity.setEmail(user.email());
        entity.setName(user.name());
        entity.setPasswordHash(user.passwordHash());
        entity.setGoogleSubject(user.googleSubject());
        entity.setRole(user.role());
        if (user.baseCurrency() != null && !user.baseCurrency().isBlank()) {
            entity.setBaseCurrency(user.baseCurrency());
        }
        entity.setCreatedAt(user.createdAt());
        entity.setUpdatedAt(user.updatedAt());
        return toIdentityUser(userRepository.save(entity));
    }

    @Override
    public long countUsers() {
        return userRepository.count();
    }

    private IdentityUser toIdentityUser(UserEntity entity) {
        return new IdentityUser(
                entity.getId(),
                entity.getEmail(),
                entity.getName(),
                entity.getPasswordHash(),
                entity.getGoogleSubject(),
                entity.getRole(),
                entity.getBaseCurrency(),
                entity.getCreatedAt(),
                entity.getUpdatedAt());
    }
}
