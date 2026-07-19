package com.example.kakeibo.contexts.identity.infrastructure.persistence;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AuthSecurityEventRepository extends JpaRepository<AuthSecurityEventEntity, UUID> {
}
