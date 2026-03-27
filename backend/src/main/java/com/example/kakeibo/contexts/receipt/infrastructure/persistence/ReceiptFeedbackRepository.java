package com.example.kakeibo.contexts.receipt.infrastructure.persistence;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReceiptFeedbackRepository extends JpaRepository<ReceiptFeedbackEntity, UUID> {}

