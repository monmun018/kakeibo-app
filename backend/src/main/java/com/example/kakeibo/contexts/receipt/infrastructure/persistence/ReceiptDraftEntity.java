package com.example.kakeibo.contexts.receipt.infrastructure.persistence;

import com.example.kakeibo.contexts.categories.infrastructure.persistence.CategoryEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "receipt_drafts")
public class ReceiptDraftEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.AUTO)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "receipt_id", nullable = false)
    private ReceiptSessionEntity receipt;

    @Column(name = "merchant_name")
    private String merchantName;

    @Column(name = "purchased_at")
    private LocalDate purchasedAt;

    @Column(name = "currency")
    private String currency;

    @Column(name = "subtotal")
    private BigDecimal subtotal;

    @Column(name = "tax")
    private BigDecimal tax;

    @Column(name = "total")
    private BigDecimal total;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "category_id")
    private CategoryEntity category;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "warnings_json", nullable = false, columnDefinition = "jsonb")
    private String warningsJson;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "items_json", nullable = false, columnDefinition = "jsonb")
    private String itemsJson;

    @Column(name = "confidence_score")
    private BigDecimal confidenceScore;

    @Column(name = "ocr_provider")
    private String ocrProvider;

    @Column(name = "ocr_engine")
    private String ocrEngine;

    @Column(name = "parser_provider")
    private String parserProvider;

    @Column(name = "parser_model")
    private String parserModel;

    @Column(name = "parser_prompt_version")
    private String parserPromptVersion;

    @Column(name = "raw_ocr_text_ref")
    private String rawOcrTextRef;

    @Column(name = "raw_ai_output_ref")
    private String rawAiOutputRef;

    @Column(name = "draft_status", nullable = false)
    private String draftStatus;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;
}
