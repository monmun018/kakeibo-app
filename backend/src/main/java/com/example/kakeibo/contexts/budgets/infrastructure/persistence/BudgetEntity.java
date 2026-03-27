package com.example.kakeibo.contexts.budgets.infrastructure.persistence;

import com.example.kakeibo.contexts.categories.infrastructure.persistence.CategoryEntity;
import com.example.kakeibo.contexts.identity.infrastructure.persistence.UserEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "budgets")
public class BudgetEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.AUTO)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private UserEntity user;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "category_id", nullable = false)
    private CategoryEntity category;

    @Column(nullable = false)
    private BigDecimal amount;

    @Column(nullable = false)
    private String period; // MONTHLY

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate; // First day of month

    @Column(name = "end_date", nullable = false)
    private LocalDate endDate; // Last day of month

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;
}
