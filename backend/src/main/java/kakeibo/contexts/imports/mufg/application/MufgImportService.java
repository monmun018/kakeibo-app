package kakeibo.contexts.imports.mufg.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import kakeibo.contexts.imports.application.port.BankSourceRegistry;
import kakeibo.contexts.imports.application.port.BankSourceRegistry.BatchReservationResult;
import kakeibo.contexts.imports.application.port.BankSourceRegistry.DuplicateCheckResult;
import kakeibo.contexts.imports.application.port.BankSourceRegistry.SourceReservationItem;
import kakeibo.contexts.imports.domain.source.BankSourceMode;
import kakeibo.contexts.imports.mufg.domain.MufgCsvParseResult;
import kakeibo.contexts.imports.mufg.domain.MufgCsvPreviewItem;
import kakeibo.contexts.imports.mufg.domain.MufgCsvRow;
import kakeibo.contexts.imports.mufg.domain.MufgSourceNormalizer;
import kakeibo.contexts.imports.mufg.infrastructure.csv.MufgCsvParser;
import kakeibo.contexts.imports.rules.application.BankImportRuleService;
import kakeibo.contexts.imports.rules.application.BankImportRuleService.RuleMatchResult;
import kakeibo.contexts.imports.rules.domain.BankImportRule;
import kakeibo.contexts.imports.rules.domain.RuleApplicationMode;
import kakeibo.contexts.ledger.account.application.AccountQueryService;
import kakeibo.contexts.ledger.account.application.AccountQueryService.AccountResult;
import kakeibo.contexts.ledger.account.application.AccountQueryService.ListAccountsQuery;
import kakeibo.contexts.ledger.account.domain.AccountProvider;
import kakeibo.contexts.ledger.account.domain.AccountRepository;
import kakeibo.contexts.ledger.account.domain.WalletAccount;
import kakeibo.contexts.ledger.category.domain.Category;
import kakeibo.contexts.ledger.category.domain.CategoryRepository;
import kakeibo.contexts.ledger.transaction.application.RecordImportedTransactionCommand;
import kakeibo.contexts.ledger.transaction.application.RecordTransferCommand;
import kakeibo.contexts.ledger.transaction.application.TransactionCommandResult;
import kakeibo.contexts.ledger.transaction.application.TransactionCommandService;
import kakeibo.contexts.ledger.transaction.domain.Money;
import kakeibo.contexts.ledger.transaction.domain.PostingStatus;
import kakeibo.contexts.ledger.transaction.domain.TransactionSource;
import kakeibo.contexts.ledger.transaction.domain.TransactionSourceRepository;
import kakeibo.contexts.ledger.transaction.domain.TransactionType;
import kakeibo.platform.id.UuidGenerator;
import kakeibo.sharedkernel.application.NotFoundException;
import kakeibo.sharedkernel.domain.CategoryType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Coordinates MUFG CSV non-mutating signed preview generation, transactional batch commit with
 * duplicate reservation, and source-snapshot reset.
 */
@Service
public class MufgImportService {

    private static final Logger log = LoggerFactory.getLogger(MufgImportService.class);
    private static final short MUFG_PROVIDER_CODE = 101;

    private final MufgCsvParser parser;
    private final MufgSourceNormalizer canonicalizer;
    private final BankSourceRegistry sourceRegistry;
    private final BankImportRuleService ruleService;
    private final AccountRepository accounts;
    private final AccountQueryService accountQueries;
    private final CategoryRepository categories;
    private final TransactionCommandService transactionCommandService;
    private final TransactionSourceRepository transactionSources;
    private final TransactionTemplate transactionTemplate;
    private final MufgPreviewTokenCodec previewTokenCodec;

    /**
     * Constructs the MUFG import coordinator and derives a {@link TransactionTemplate} from the
     * supplied {@code transactionManager} for scoped commit/reservation transactions.
     */
    @Autowired
    public MufgImportService(
            MufgCsvParser parser,
            MufgSourceNormalizer canonicalizer,
            BankSourceRegistry sourceRegistry,
            BankImportRuleService ruleService,
            AccountRepository accounts,
            AccountQueryService accountQueries,
            CategoryRepository categories,
            TransactionCommandService transactionCommandService,
            TransactionSourceRepository transactionSources,
            PlatformTransactionManager transactionManager,
            MufgPreviewTokenCodec previewTokenCodec) {
        this.parser = parser;
        this.canonicalizer = canonicalizer;
        this.sourceRegistry = sourceRegistry;
        this.ruleService = ruleService;
        this.accounts = accounts;
        this.accountQueries = accountQueries;
        this.categories = categories;
        this.transactionCommandService = transactionCommandService;
        this.transactionSources = transactionSources;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.previewTokenCodec = previewTokenCodec;
    }

    /**
     * Parses an uploaded MUFG CSV without mutating Ledger state, checks duplicates, proposes
     * rule-based classifications, and returns a signed {@code previewToken} for subsequent commit.
     */
    public MufgPreviewResult preview(
            UUID userId, UUID accountId, BankSourceMode sourceMode, byte[] fileBytes) {
        WalletAccount account = requireMufgAccount(userId, accountId);

        MufgCsvParseResult parseResult = parser.parse(fileBytes);
        List<MufgCsvRow> rows = parseResult.rows();

        List<String> docIds = new ArrayList<>();
        Map<String, MufgCsvRow> rowByDocId = new LinkedHashMap<>();
        Map<String, String> rowHashByDocId = new LinkedHashMap<>();

        for (MufgCsvRow row : rows) {
            String rowHash = canonicalizer.computeRowHash(row);
            String docId =
                    canonicalizer.computeDocumentId(userId, accountId, MUFG_PROVIDER_CODE, rowHash);
            docIds.add(docId);
            rowByDocId.put(docId, row);
            rowHashByDocId.put(docId, rowHash);
        }

        DuplicateCheckResult dupResult =
                sourceRegistry.checkDuplicates(userId, accountId, MUFG_PROVIDER_CODE, docIds);

        List<BankImportRule> applicableRules =
                ruleService.loadApplicableRules(userId, MUFG_PROVIDER_CODE, accountId);

        Map<UUID, Category> categoriesById =
                categories.findByUserId(userId).stream()
                        .collect(Collectors.toMap(Category::id, Function.identity(), (a, b) -> a));

        List<AccountResult> userAccounts = accountQueries.listByUser(new ListAccountsQuery(userId));

        List<MufgCsvPreviewItem> items = new ArrayList<>();
        List<TrustedPreviewRow> trustedRows = new ArrayList<>();
        int duplicateCount = 0;
        int newCount = 0;

        for (int i = 0; i < rows.size(); i++) {
            MufgCsvRow row = rows.get(i);
            String docId = docIds.get(i);
            String rowHash = rowHashByDocId.get(docId);
            String dupStatus = dupResult.documentStatus().getOrDefault(docId, "NEW");

            if ("COMMITTED".equals(dupStatus) || "RESERVED".equals(dupStatus)) {
                duplicateCount++;
            } else {
                newCount++;
            }

            RuleMatchResult matchResult =
                    ruleService.matchRules(applicableRules, row.summary(), row.details());
            List<String> matchedRuleNames =
                    matchResult.matchedRules().stream().map(BankImportRule::name).toList();

            String proposedType = row.baseDirection();
            UUID proposedCategoryId = null;
            UUID proposedTargetAccountId = null;

            if (matchResult.winningTransferRule() != null
                    && "expense".equals(row.baseDirection())
                    && matchResult.winningTransferRule().action().applicationMode()
                            == RuleApplicationMode.AUTO) {
                proposedTargetAccountId =
                        resolveTransferTargetAccount(
                                account,
                                userAccounts,
                                matchResult.winningTransferRule().action().suggestedTargetAccountId(),
                                matchResult.winningTransferRule().action().suggestedTargetProviderCode());
                if (proposedTargetAccountId != null) {
                    proposedType = "transfer";
                }
            } else if (matchResult.winningCategoryRule() != null
                    && matchResult.winningCategoryRule().action().applicationMode()
                            == RuleApplicationMode.AUTO) {
                UUID suggestedCategoryId = matchResult.winningCategoryRule().action().suggestedCategoryId();
                if (suggestedCategoryId != null) {
                    Category category = categoriesById.get(suggestedCategoryId);
                    if (category != null && category.type() == CategoryType.of(row.baseDirection())) {
                        proposedCategoryId = category.id();
                    }
                }
            }

            MufgCsvPreviewItem.BankFields bankFields =
                    new MufgCsvPreviewItem.BankFields(
                            row.txnDate(),
                            row.summary(),
                            row.details(),
                            row.counterpartyName(),
                            row.amount(),
                            row.direction(),
                            row.runningBalance());

            MufgCsvPreviewItem.Proposal proposal =
                    new MufgCsvPreviewItem.Proposal(
                            proposedType, proposedCategoryId, proposedTargetAccountId);

            String rowId = "row-" + row.rowNumber();
            items.add(
                    new MufgCsvPreviewItem(
                            rowId,
                            rowHash,
                            sourceMode,
                            bankFields,
                            proposal,
                            matchedRuleNames,
                            dupStatus,
                            List.of()));

            trustedRows.add(
                    new TrustedPreviewRow(
                            rowId,
                            rowHash,
                            row.txnDate().toString(),
                            row.summary(),
                            row.details(),
                            row.counterpartyName(),
                            row.amount().toPlainString(),
                            row.direction(),
                            row.runningBalance() != null ? row.runningBalance().toPlainString() : null,
                            row.paymentAmount() != null ? row.paymentAmount().toPlainString() : null,
                            row.depositAmount() != null ? row.depositAmount().toPlainString() : null,
                            row.fundsStatus(),
                            row.baseDirection(),
                            proposedType,
                            proposedCategoryId,
                            proposedTargetAccountId));
        }

        String previewId = UuidGenerator.nextUuid().toString();
        String previewToken =
                previewTokenCodec.generatePreviewToken(
                        previewId, userId, accountId, sourceMode, rows.size(), trustedRows);

        return new MufgPreviewResult(
                previewId,
                previewToken,
                accountId,
                sourceMode,
                rows.size(),
                newCount,
                duplicateCount,
                items,
                parseResult.warnings());
    }

    /** Commits selected preview rows using the default {@code SKIP} deduplication strategy. */
    public MufgCommitResult commit(
            UUID userId,
            UUID accountId,
            BankSourceMode sourceMode,
            String previewToken,
            List<MufgCommitItemRequest> items) {
        return commit(userId, accountId, sourceMode, previewToken, items, "SKIP");
    }

    /**
     * Validates {@code previewToken}, reserves source documents, and commits selected rows under the
     * requested duplicate policy ({@code SKIP} or all-or-nothing {@code ABORT}), signaling {@code
     * sourceRecoveryPending} when post-commit source reconciliation is deferred.
     */
    public MufgCommitResult commit(
            UUID userId,
            UUID accountId,
            BankSourceMode sourceMode,
            String previewToken,
            List<MufgCommitItemRequest> items,
            String dedupeStrategyValue) {
        WalletAccount account = requireMufgAccount(userId, accountId);
        Map<String, TrustedPreviewRow> trustedByRowId =
                previewTokenCodec.validateAndRestorePreview(previewToken, userId, accountId, sourceMode);
        DedupeStrategy dedupeStrategy = DedupeStrategy.from(dedupeStrategyValue);

        if (items == null || items.isEmpty()) {
            return new MufgCommitResult(0, 0, false, List.of());
        }

        Set<String> seenRowIds = new HashSet<>();
        for (MufgCommitItemRequest item : items) {
            if (!seenRowIds.add(item.rowId())) {
                throw new IllegalArgumentException(
                        "DUPLICATE_COMMIT_ROW: Duplicate rowId in commit batch: " + item.rowId());
            }
        }

        List<SourceReservationItem> reservationItems = new ArrayList<>();
        Map<String, ValidatedCommitItem> trustedItemByDocId = new LinkedHashMap<>();

        for (MufgCommitItemRequest item : items) {
            TrustedPreviewRow trustedRow = trustedByRowId.get(item.rowId());
            if (trustedRow == null) {
                throw new IllegalArgumentException(
                        "UNKNOWN_ROW_ID: Row ID not found in preview: " + item.rowId());
            }
            if (!Objects.equals(item.sourceRowHash(), trustedRow.rowHash())) {
                throw new IllegalArgumentException(
                        "SOURCE_INTEGRITY_ERROR: sourceRowHash does not match the signed preview state");
            }

            String baseDir = trustedRow.baseDirection();
            String requestedType =
                    item.type() != null && !item.type().isBlank()
                            ? item.type().trim().toLowerCase(Locale.ROOT)
                            : baseDir;

            if (!"income".equals(requestedType)
                    && !"expense".equals(requestedType)
                    && !"transfer".equals(requestedType)) {
                throw new IllegalArgumentException(
                        "INVALID_TYPE: Invalid transaction type: " + requestedType);
            }
            if (item.bankFields() != null && item.bankFields().amount() != null) {
                if (item.bankFields().amount().compareTo(BigDecimal.ZERO) <= 0) {
                    throw new IllegalArgumentException("INVALID_AMOUNT: Override amount must be positive");
                }
            }

            if ("transfer".equals(requestedType)) {
                if (item.targetAccountId() == null) {
                    throw new IllegalArgumentException("targetAccountId is required for transfer");
                }
                if (item.targetAccountId().equals(accountId)) {
                    throw new IllegalArgumentException("Transfer accounts must be different");
                }
                WalletAccount targetAcc = accounts.requireOwned(userId, item.targetAccountId());
                if (targetAcc.currency() != account.currency()) {
                    throw new IllegalArgumentException("Transfer currency must match both accounts");
                }
            } else {
                if (item.categoryId() != null) {
                    categories
                            .findOwned(userId, item.categoryId())
                            .orElseThrow(() -> new NotFoundException("Category not found or not owned"));
                }
            }

            String docId =
                    canonicalizer.computeDocumentId(
                            userId, accountId, MUFG_PROVIDER_CODE, trustedRow.rowHash());

            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("date", trustedRow.txnDate());
            payload.put("summary", trustedRow.summary());
            payload.put("details", trustedRow.details());
            payload.put("paymentAmount", trustedRow.paymentAmount());
            payload.put("depositAmount", trustedRow.depositAmount());
            payload.put("runningBalance", trustedRow.runningBalance());
            payload.put("fundsStatus", trustedRow.fundsStatus());
            payload.put("direction", trustedRow.direction());

            reservationItems.add(new SourceReservationItem(docId, trustedRow.rowHash(), payload));
            trustedItemByDocId.put(docId, new ValidatedCommitItem(trustedRow, item));
        }

        String reservationOwner =
                previewTokenCodec.deriveReservationOwner(previewToken, dedupeStrategy.name(), items);

        // Step 1: Reserve batch in MongoDB (outside Postgres transaction)
        BatchReservationResult resResult;
        try {
            resResult =
                    sourceRegistry.reserveBatch(
                            userId, accountId, MUFG_PROVIDER_CODE, reservationOwner, reservationItems);
        } catch (RuntimeException e) {
            sourceRegistry.releaseBatch(reservationOwner);
            throw e;
        }

        if (!resResult.busyConflicts().isEmpty()) {
            sourceRegistry.releaseBatch(reservationOwner);
            throw new IllegalStateException(
                    "IMPORT_RESERVATION_CONFLICT: Some items are currently being processed by another import operation: "
                            + resResult.busyConflicts());
        }

        if (dedupeStrategy == DedupeStrategy.ABORT && !resResult.committedDuplicates().isEmpty()) {
            sourceRegistry.releaseBatch(reservationOwner);
            throw new IllegalStateException(
                    "SOURCE_DUPLICATE: Selected batch contains already committed source rows: "
                            + resResult.committedDuplicates());
        }

        if (resResult.reserved().isEmpty()) {
            return new MufgCommitResult(0, resResult.committedDuplicates().size(), false, List.of());
        }

        // Step 2: PostgreSQL Batch Transaction
        PostgresBatchResult batchResult;
        try {
            batchResult =
                    transactionTemplate.execute(
                            status -> {
                                List<UUID> txIds = new ArrayList<>();
                                Map<String, UUID> docIdToTxId = new LinkedHashMap<>();
                                for (String docId : resResult.reserved()) {
                                    ValidatedCommitItem valItem = trustedItemByDocId.get(docId);
                                    if (valItem == null) continue;
                                    TrustedPreviewRow trustedRow = valItem.trustedRow();
                                    MufgCommitItemRequest req = valItem.request();

                                    LocalDate effectiveTxnDate;
                                    BigDecimal effectiveAmount;
                                    String effectiveCounterparty;
                                    String effectiveType;
                                    BankSourceMode transactionSourceMode =
                                            deriveTransactionSourceMode(trustedRow, req);

                                    if (req.bankFields() != null) {
                                        effectiveTxnDate =
                                                req.bankFields().txnDate() != null
                                                        ? req.bankFields().txnDate()
                                                        : LocalDate.parse(trustedRow.txnDate());
                                        effectiveAmount =
                                                req.bankFields().amount() != null
                                                        ? req.bankFields().amount()
                                                        : new BigDecimal(trustedRow.amount());
                                        effectiveCounterparty =
                                                req.bankFields().counterpartyName() != null
                                                                && !req.bankFields().counterpartyName().isBlank()
                                                        ? req.bankFields().counterpartyName().trim()
                                                        : trustedRow.counterpartyName();
                                    } else {
                                        effectiveTxnDate = LocalDate.parse(trustedRow.txnDate());
                                        effectiveAmount = new BigDecimal(trustedRow.amount());
                                        effectiveCounterparty = trustedRow.counterpartyName();
                                    }

                                    effectiveType =
                                            req.type() != null && !req.type().isBlank()
                                                    ? req.type().trim().toLowerCase(Locale.ROOT)
                                                    : trustedRow.baseDirection();

                                    String description =
                                            req.notes() != null && !req.notes().isBlank()
                                                    ? req.notes()
                                                    : (trustedRow.details() != null && !trustedRow.details().isBlank()
                                                            ? trustedRow.details()
                                                            : trustedRow.summary());

                                    UUID txId;
                                    if ("transfer".equalsIgnoreCase(effectiveType)) {
                                        RecordTransferCommand cmd =
                                                new RecordTransferCommand(
                                                        userId,
                                                        "mufg-transfer-" + docId,
                                                        accountId,
                                                        req.targetAccountId(),
                                                        effectiveAmount,
                                                        effectiveTxnDate,
                                                        description);
                                        TransactionCommandResult cmdResult =
                                                transactionCommandService.recordTransfer(cmd);
                                        txId = cmdResult.transactionId();
                                        transactionSources.upsert(
                                                txId,
                                                new TransactionSource(
                                                        MUFG_PROVIDER_CODE, accountId, docId, transactionSourceMode.code()));
                                    } else {
                                        TransactionType txType =
                                                "income".equalsIgnoreCase(effectiveType)
                                                        ? TransactionType.INCOME
                                                        : TransactionType.EXPENSE;
                                        RecordImportedTransactionCommand cmd =
                                                new RecordImportedTransactionCommand(
                                                        userId,
                                                        accountId,
                                                        req.categoryId(),
                                                        txType,
                                                        new Money(effectiveAmount, account.currency()),
                                                        effectiveTxnDate,
                                                        effectiveCounterparty,
                                                        description,
                                                        PostingStatus.POSTED,
                                                        transactionSourceMode == BankSourceMode.FLEXIBLE,
                                                        "mufg:" + docId,
                                                        OffsetDateTime.now(),
                                                        new TransactionSource(
                                                                MUFG_PROVIDER_CODE,
                                                                accountId,
                                                                docId,
                                                                transactionSourceMode.code()));
                                        txId = transactionCommandService.recordImportedTransaction(cmd);
                                    }

                                    txIds.add(txId);
                                    docIdToTxId.put(docId, txId);
                                }

                                // Final ownership fence: the SQL transaction may outlive the original Mongo lease.
                                if (!sourceRegistry.renewBatch(reservationOwner, resResult.reserved())) {
                                    throw new IllegalStateException(
                                            "IMPORT_RESERVATION_LOST: Source reservation ownership changed before commit");
                                }

                                return new PostgresBatchResult(txIds, docIdToTxId);
                            });
        } catch (Exception e) {
            sourceRegistry.releaseBatch(reservationOwner);
            throw e;
        }

        if (batchResult == null) {
            sourceRegistry.releaseBatch(reservationOwner);
            throw new IllegalStateException("PostgreSQL batch transaction returned empty result");
        }

        // Step 3: Finalize MongoDB (outside Postgres transaction)
        boolean sourceRecoveryPending = false;
        try {
            int finalized = sourceRegistry.finalizeBatch(reservationOwner, batchResult.docIdToTxId());
            if (finalized < batchResult.docIdToTxId().size()) {
                sourceRecoveryPending = true;
            }
        } catch (Exception e) {
            log.warn("Failed to finalize MongoDB batch for owner {}", reservationOwner, e);
            sourceRecoveryPending = true;
        }

        return new MufgCommitResult(
                batchResult.txIds().size(),
                resResult.committedDuplicates().size(),
                sourceRecoveryPending,
                batchResult.txIds());
    }

    /** Restores a FLEXIBLE MUFG-imported transaction back to its immutable source statement state. */
    public MufgResetResult resetFromSource(
            UUID userId, UUID accountId, UUID transactionId, String sourceDocId) {
        TransactionSource source =
                transactionSources
                        .find(transactionId)
                        .filter(
                                candidate ->
                                        candidate.providerCode() != null
                                                && candidate.providerCode() == MUFG_PROVIDER_CODE
                                                && sourceDocId.equals(candidate.sourceDocumentRef()))
                        .orElseThrow(
                                () ->
                                        new NotFoundException(
                                                "SOURCE_INTEGRITY_ERROR: Transaction source does not match MUFG document"));
        if (source.sourceMode() == null || source.sourceMode() != BankSourceMode.FLEXIBLE.code()) {
            throw new IllegalArgumentException(
                    "SOURCE_RESET_NOT_ALLOWED: Only FLEXIBLE MUFG transactions can be reset");
        }

        UUID sourceAccountId = resolveSourceAccountId(accountId, source);
        accounts.requireOwned(userId, sourceAccountId);

        Optional<Map<String, Object>> payloadOpt =
                sourceRegistry.loadSourcePayload(userId, sourceAccountId, MUFG_PROVIDER_CODE, sourceDocId);

        if (payloadOpt.isEmpty()) {
            throw new NotFoundException(
                    "SOURCE_PAYLOAD_NOT_FOUND: Source statement row not found or not committed");
        }

        Map<String, Object> payload = payloadOpt.get();
        String rawDateStr = (String) payload.get("date");
        LocalDate rawDate = LocalDate.parse(rawDateStr);

        String paymentAmountStr = (String) payload.get("paymentAmount");
        String depositAmountStr = (String) payload.get("depositAmount");
        String rawAmountStr = (String) payload.get("amount");

        TransactionType baseType;
        if (paymentAmountStr != null && !paymentAmountStr.isBlank()) {
            baseType = TransactionType.EXPENSE;
            rawAmountStr = paymentAmountStr;
        } else if (depositAmountStr != null && !depositAmountStr.isBlank()) {
            baseType = TransactionType.INCOME;
            rawAmountStr = depositAmountStr;
        } else {
            String directionStr = (String) payload.get("direction");
            if (directionStr != null && directionStr.contains("入金")) {
                baseType = TransactionType.INCOME;
            } else {
                baseType = TransactionType.EXPENSE;
            }
        }
        BigDecimal rawAmount = new BigDecimal(rawAmountStr.replace(",", ""));

        String rawSummary = (String) payload.get("summary");
        String rawDetails = (String) payload.get("details");
        String counterpartySource =
                rawDetails != null && !rawDetails.isBlank() ? rawDetails : rawSummary;
        String rawCounterparty = canonicalizer.normalizeForDisplay(counterpartySource);
        String rawDescription =
                rawSummary != null && rawDetails != null
                        ? rawSummary + " / " + rawDetails
                        : (rawDetails != null ? rawDetails : rawSummary);

        UUID resetId =
                transactionTemplate.execute(
                        status ->
                                transactionCommandService.resetTransactionFromSource(
                                        userId,
                                        transactionId,
                                        sourceAccountId,
                                        rawDate,
                                        rawAmount,
                                        baseType,
                                        rawCounterparty,
                                        rawDescription));

        return new MufgResetResult(resetId, "Transaction restored from source statement");
    }

    /**
     * Marks a row as original only while every persisted value still matches the signed preview. The
     * request-wide mode is a transport compatibility field; provenance belongs to each transaction
     * and is derived from the actual user edits.
     */
    private BankSourceMode deriveTransactionSourceMode(
            TrustedPreviewRow trustedRow, MufgCommitItemRequest request) {
        MufgCsvPreviewItem.BankFields fields = request.bankFields();
        LocalDate effectiveDate =
                fields != null && fields.txnDate() != null
                        ? fields.txnDate()
                        : LocalDate.parse(trustedRow.txnDate());
        BigDecimal effectiveAmount =
                fields != null && fields.amount() != null
                        ? fields.amount()
                        : new BigDecimal(trustedRow.amount());
        String effectiveCounterparty =
                fields != null && fields.counterpartyName() != null && !fields.counterpartyName().isBlank()
                        ? fields.counterpartyName().trim()
                        : trustedRow.counterpartyName();
        String effectiveType =
                request.type() != null && !request.type().isBlank()
                        ? request.type().trim().toLowerCase(Locale.ROOT)
                        : trustedRow.baseDirection();
        String originalDescription =
                trustedRow.details() != null && !trustedRow.details().isBlank()
                        ? trustedRow.details()
                        : trustedRow.summary();
        String effectiveDescription =
                request.notes() != null && !request.notes().isBlank()
                        ? request.notes()
                        : originalDescription;

        boolean unchanged =
                effectiveDate.equals(LocalDate.parse(trustedRow.txnDate()))
                        && effectiveAmount.compareTo(new BigDecimal(trustedRow.amount())) == 0
                        && Objects.equals(effectiveCounterparty, trustedRow.counterpartyName())
                        && Objects.equals(effectiveType, trustedRow.defaultType())
                        && Objects.equals(request.categoryId(), trustedRow.defaultCategoryId())
                        && Objects.equals(request.targetAccountId(), trustedRow.defaultTargetAccountId())
                        && Objects.equals(effectiveDescription, originalDescription);
        return unchanged ? BankSourceMode.STRICT : BankSourceMode.FLEXIBLE;
    }

    /** Recovers the original import account while keeping compatibility with legacy source rows. */
    private UUID resolveSourceAccountId(UUID currentAccountId, TransactionSource source) {
        if (source.providerAccountRef() == null || source.providerAccountRef().isBlank()) {
            return currentAccountId;
        }
        try {
            return UUID.fromString(source.providerAccountRef());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(
                    "SOURCE_INTEGRITY_ERROR: MUFG source account reference is invalid", e);
        }
    }

    private WalletAccount requireMufgAccount(UUID userId, UUID accountId) {
        WalletAccount account = accounts.requireOwned(userId, accountId);
        if (account.provider() != AccountProvider.MUFG) {
            throw new IllegalArgumentException(
                    "ACCOUNT_PROVIDER_MISMATCH: Account is not configured with MUFG provider");
        }
        return account;
    }

    /** Resolves a transfer rule target only when it is compatible with the imported MUFG account. */
    private UUID resolveTransferTargetAccount(
            WalletAccount sourceAccount,
            List<AccountResult> userAccounts,
            UUID explicitTargetAccountId,
            Short targetProviderCode) {
        if (explicitTargetAccountId != null) {
            return userAccounts.stream()
                    .filter(candidate -> explicitTargetAccountId.equals(candidate.id()))
                    .filter(candidate -> !sourceAccount.id().equals(candidate.id()))
                    .filter(candidate -> candidate.currency() == sourceAccount.currency())
                    .map(AccountResult::id)
                    .findFirst()
                    .orElse(null);
        }
        if (targetProviderCode == null) {
            return null;
        }
        return userAccounts.stream()
                .filter(candidate -> targetProviderCode.equals(candidate.providerCode()))
                .filter(candidate -> !sourceAccount.id().equals(candidate.id()))
                .filter(candidate -> candidate.currency() == sourceAccount.currency())
                .map(AccountResult::id)
                .findFirst()
                .orElse(null);
    }

    /** One commit row selected by the user from a signed MUFG preview. */
    public record MufgCommitItemRequest(
            String rowId,
            String sourceRowHash,
            String type,
            UUID categoryId,
            UUID targetAccountId,
            String notes,
            MufgCsvPreviewItem.BankFields bankFields) {}

    /** Signed preview row snapshot preserved inside a MUFG preview token. */
    public record TrustedPreviewRow(
            String rowId,
            String rowHash,
            String txnDate,
            String summary,
            String details,
            String counterpartyName,
            String amount,
            String direction,
            String runningBalance,
            String paymentAmount,
            String depositAmount,
            String fundsStatus,
            String baseDirection,
            String defaultType,
            UUID defaultCategoryId,
            UUID defaultTargetAccountId) {}

    private record ValidatedCommitItem(TrustedPreviewRow trustedRow, MufgCommitItemRequest request) {}

    private record PostgresBatchResult(List<UUID> txIds, Map<String, UUID> docIdToTxId) {}

    private enum DedupeStrategy {
        SKIP,
        ABORT;

        static DedupeStrategy from(String value) {
            if (value == null || value.isBlank()) {
                return SKIP;
            }
            try {
                return valueOf(value.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException(
                        "INVALID_DEDUPE_STRATEGY: Only SKIP or ABORT is supported", e);
            }
        }
    }
}
