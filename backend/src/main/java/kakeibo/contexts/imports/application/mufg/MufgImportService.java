package kakeibo.contexts.imports.application.mufg;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import kakeibo.contexts.imports.application.port.BankSourceRegistryPort;
import kakeibo.contexts.imports.application.port.BankSourceRegistryPort.BatchReservationResult;
import kakeibo.contexts.imports.application.port.BankSourceRegistryPort.DuplicateCheckResult;
import kakeibo.contexts.imports.application.port.BankSourceRegistryPort.SourceReservationItem;
import kakeibo.contexts.imports.application.rules.BankImportRuleService;
import kakeibo.contexts.imports.application.rules.BankImportRuleService.RuleMatchResult;
import kakeibo.contexts.imports.domain.mufg.MufgCsvParseResult;
import kakeibo.contexts.imports.domain.mufg.MufgCsvPreviewItem;
import kakeibo.contexts.imports.domain.mufg.MufgCsvRow;
import kakeibo.contexts.imports.domain.mufg.MufgSourceNormalizer;
import kakeibo.contexts.imports.domain.rules.BankImportRule;
import kakeibo.contexts.imports.domain.rules.BankImportRuleTemplate;
import kakeibo.contexts.imports.domain.source.BankSourceMode;
import kakeibo.contexts.imports.infrastructure.csv.mufg.MufgCsvParser;
import kakeibo.contexts.ledger.account.application.AccountQueryService;
import kakeibo.contexts.ledger.account.application.AccountQueryService.AccountResult;
import kakeibo.contexts.ledger.account.application.AccountQueryService.ListAccountsQuery;
import kakeibo.contexts.ledger.account.domain.AccountProvider;
import kakeibo.contexts.ledger.account.domain.AccountRepository;
import kakeibo.contexts.ledger.account.domain.WalletAccount;
import kakeibo.contexts.ledger.transaction.application.RecordEntryCommand;
import kakeibo.contexts.ledger.transaction.application.RecordImportedTransactionCommand;
import kakeibo.contexts.ledger.transaction.application.TransactionCommandService;
import kakeibo.contexts.ledger.transaction.domain.Money;
import kakeibo.contexts.ledger.transaction.domain.TransactionSource;
import kakeibo.contexts.ledger.transaction.domain.TransactionType;
import kakeibo.sharedkernel.application.NotFoundException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MufgImportService {

  private static final short MUFG_PROVIDER_CODE = 101;
  private static final long PREVIEW_TOKEN_TTL_MINUTES = 30;

  private final MufgCsvParser parser;
  private final MufgSourceNormalizer canonicalizer;
  private final BankSourceRegistryPort sourceRegistry;
  private final BankImportRuleService ruleService;
  private final AccountRepository accounts;
  private final AccountQueryService accountQueries;
  private final TransactionCommandService transactionCommandService;
  private final byte[] tokenSecret;

  public MufgImportService(
      MufgCsvParser parser,
      MufgSourceNormalizer canonicalizer,
      BankSourceRegistryPort sourceRegistry,
      BankImportRuleService ruleService,
      AccountRepository accounts,
      AccountQueryService accountQueries,
      TransactionCommandService transactionCommandService,
      @Value("${app.security.jwt.secret:dev-mufg-token-secret-change-me-32-bytes}")
          String tokenSecret) {
    this.parser = parser;
    this.canonicalizer = canonicalizer;
    this.sourceRegistry = sourceRegistry;
    this.ruleService = ruleService;
    this.accounts = accounts;
    this.accountQueries = accountQueries;
    this.transactionCommandService = transactionCommandService;
    this.tokenSecret = tokenSecret.getBytes(StandardCharsets.UTF_8);
  }

  public MufgSetupInfo getSetupInfo(UUID userId) {
    List<AccountResult> allAccounts = accountQueries.listByUser(new ListAccountsQuery(userId));
    List<AccountResult> eligible =
        allAccounts.stream().filter(a -> a.provider() == AccountProvider.MUFG).toList();

    List<BankImportRule> rules = ruleService.listRules(userId, MUFG_PROVIDER_CODE);
    List<BankImportRuleTemplate> templates = ruleService.listTemplates(MUFG_PROVIDER_CODE);

    return new MufgSetupInfo(eligible, rules, templates, !eligible.isEmpty());
  }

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

    List<MufgCsvPreviewItem> items = new ArrayList<>();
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
          ruleService.matchRules(
              userId, MUFG_PROVIDER_CODE, accountId, row.summary(), row.details());
      List<String> matchedRuleNames =
          matchResult.matchedRules().stream().map(BankImportRule::name).toList();

      String proposedType = row.baseDirection();
      UUID proposedCategoryId = null;
      UUID proposedTargetAccountId = null;

      if (matchResult.winningTransferRule() != null) {
        proposedType = "transfer";
        proposedTargetAccountId =
            matchResult.winningTransferRule().action().suggestedTargetAccountId();
      } else if (matchResult.winningCategoryRule() != null) {
        proposedCategoryId = matchResult.winningCategoryRule().action().suggestedCategoryId();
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
    }

    String previewId = UUID.randomUUID().toString();
    String previewToken =
        generatePreviewToken(previewId, userId, accountId, sourceMode, rows.size());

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

  @Transactional
  public MufgCommitResult commit(
      UUID userId,
      UUID accountId,
      BankSourceMode sourceMode,
      String previewToken,
      List<MufgCommitItemRequest> items) {
    WalletAccount account = requireMufgAccount(userId, accountId);
    validatePreviewToken(previewToken, userId, accountId);

    if (items == null || items.isEmpty()) {
      return new MufgCommitResult(0, 0, List.of());
    }

    String reservationOwner = "mufg-commit-" + UUID.randomUUID();

    List<SourceReservationItem> reservationItems = new ArrayList<>();
    Map<String, MufgCommitItemRequest> itemByDocId = new LinkedHashMap<>();

    for (MufgCommitItemRequest item : items) {
      String docId =
          canonicalizer.computeDocumentId(
              userId, accountId, MUFG_PROVIDER_CODE, item.sourceRowHash());
      Map<String, Object> payload =
          Map.of(
              "date", item.bankFields().txnDate().toString(),
              "summary", Objects.toString(item.bankFields().summary(), ""),
              "details", Objects.toString(item.bankFields().details(), ""),
              "amount", item.bankFields().amount().toPlainString(),
              "direction", Objects.toString(item.bankFields().direction(), ""),
              "runningBalance", Objects.toString(item.bankFields().runningBalance(), ""));
      reservationItems.add(new SourceReservationItem(docId, item.sourceRowHash(), payload));
      itemByDocId.put(docId, item);
    }

    BatchReservationResult resResult =
        sourceRegistry.reserveBatch(
            userId, accountId, MUFG_PROVIDER_CODE, reservationOwner, reservationItems);

    if (!resResult.busyConflicts().isEmpty()) {
      sourceRegistry.releaseBatch(reservationOwner);
      throw new IllegalStateException(
          "IMPORT_RESERVATION_CONFLICT: Some items are currently being processed by another import operation: "
              + resResult.busyConflicts());
    }

    List<UUID> transactionIds = new ArrayList<>();
    Map<String, UUID> sourceDocIdToTxIdMap = new LinkedHashMap<>();

    for (String docId : resResult.reserved()) {
      MufgCommitItemRequest item = itemByDocId.get(docId);
      if (item == null) continue;

      String description =
          item.notes() != null && !item.notes().isBlank()
              ? item.notes()
              : (item.bankFields().details() != null
                  ? item.bankFields().details()
                  : item.bankFields().summary());

      UUID txId;
      if ("transfer".equalsIgnoreCase(item.type()) && item.targetAccountId() != null) {
        RecordEntryCommand cmd =
            new RecordEntryCommand(
                userId,
                "mufg-transfer-" + docId,
                accountId,
                null,
                TransactionType.TRANSFER,
                item.bankFields().amount(),
                account.currency(),
                item.bankFields().txnDate(),
                description);
        txId = transactionCommandService.recordEntry(cmd).transactionId();
      } else {
        TransactionType txType =
            "income".equalsIgnoreCase(item.type())
                ? TransactionType.INCOME
                : TransactionType.EXPENSE;
        RecordImportedTransactionCommand cmd =
            new RecordImportedTransactionCommand(
                userId,
                accountId,
                item.categoryId(),
                txType,
                new Money(item.bankFields().amount(), account.currency()),
                item.bankFields().txnDate(),
                item.bankFields().counterpartyName(),
                description,
                kakeibo.contexts.ledger.transaction.domain.PostingStatus.POSTED,
                false,
                "mufg:" + docId,
                OffsetDateTime.now(),
                new TransactionSource(MUFG_PROVIDER_CODE, docId, sourceMode.code()));
        txId = transactionCommandService.recordImportedTransaction(cmd);
      }

      transactionIds.add(txId);
      sourceDocIdToTxIdMap.put(docId, txId);
    }

    sourceRegistry.finalizeBatch(reservationOwner, sourceDocIdToTxIdMap);

    return new MufgCommitResult(
        resResult.reserved().size(), resResult.committedDuplicates().size(), transactionIds);
  }

  @Transactional
  public MufgResetResult resetFromSource(
      UUID userId, UUID accountId, UUID transactionId, String sourceDocId) {
    requireMufgAccount(userId, accountId);

    Optional<Map<String, Object>> payloadOpt =
        sourceRegistry.loadSourcePayload(userId, accountId, MUFG_PROVIDER_CODE, sourceDocId);

    if (payloadOpt.isEmpty()) {
      throw new NotFoundException(
          "SOURCE_PAYLOAD_NOT_FOUND: Source statement row not found or not committed");
    }

    Map<String, Object> payload = payloadOpt.get();
    String rawDateStr = (String) payload.get("date");
    LocalDate rawDate = LocalDate.parse(rawDateStr);

    String rawAmountStr = (String) payload.get("amount");
    if (rawAmountStr == null) {
      rawAmountStr = (String) payload.get("paymentAmount");
      if (rawAmountStr == null) {
        rawAmountStr = (String) payload.get("depositAmount");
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
        transactionCommandService.resetTransactionFromSource(
            userId, transactionId, rawDate, rawAmount, rawCounterparty, rawDescription);

    return new MufgResetResult(resetId, "Transaction restored from source statement");
  }

  private WalletAccount requireMufgAccount(UUID userId, UUID accountId) {
    WalletAccount account = accounts.requireOwned(userId, accountId);
    if (account.provider() != AccountProvider.MUFG) {
      throw new IllegalArgumentException(
          "ACCOUNT_PROVIDER_MISMATCH: Account is not configured with MUFG provider");
    }
    return account;
  }

  private String generatePreviewToken(
      String previewId, UUID userId, UUID accountId, BankSourceMode sourceMode, int count) {
    long expiresAt =
        Instant.now().plus(PREVIEW_TOKEN_TTL_MINUTES, ChronoUnit.MINUTES).getEpochSecond();
    String payload =
        previewId
            + ":"
            + userId
            + ":"
            + accountId
            + ":"
            + sourceMode.name()
            + ":"
            + count
            + ":"
            + expiresAt;
    String signature = sign(payload);
    return Base64.getUrlEncoder()
        .withoutPadding()
        .encodeToString((payload + ":" + signature).getBytes(StandardCharsets.UTF_8));
  }

  private void validatePreviewToken(String token, UUID userId, UUID accountId) {
    try {
      String decoded = new String(Base64.getUrlDecoder().decode(token), StandardCharsets.UTF_8);
      String[] parts = decoded.split(":");
      if (parts.length != 7) {
        throw new IllegalArgumentException("PREVIEW_TOKEN_INVALID: Malformed preview token");
      }
      String payload =
          parts[0] + ":" + parts[1] + ":" + parts[2] + ":" + parts[3] + ":" + parts[4] + ":"
              + parts[5];
      String expectedSig = sign(payload);
      if (!MessageDigest.isEqual(
          expectedSig.getBytes(StandardCharsets.UTF_8),
          parts[6].getBytes(StandardCharsets.UTF_8))) {
        throw new IllegalArgumentException("PREVIEW_TOKEN_INVALID: Token signature mismatch");
      }
      if (!userId.toString().equals(parts[1]) || !accountId.toString().equals(parts[2])) {
        throw new IllegalArgumentException("PREVIEW_TOKEN_INVALID: Token subject mismatch");
      }
      long expiresAt = Long.parseLong(parts[5]);
      if (Instant.now().getEpochSecond() > expiresAt) {
        throw new IllegalArgumentException(
            "PREVIEW_TOKEN_EXPIRED: Preview session expired, please re-upload");
      }
    } catch (Exception e) {
      if (e instanceof IllegalArgumentException iae) throw iae;
      throw new IllegalArgumentException("PREVIEW_TOKEN_INVALID: " + e.getMessage(), e);
    }
  }

  private String sign(String data) {
    try {
      Mac mac = Mac.getInstance("HmacSHA256");
      mac.init(new SecretKeySpec(tokenSecret, "HmacSHA256"));
      byte[] signature = mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(signature);
    } catch (Exception e) {
      throw new IllegalStateException("Could not compute HMAC signature", e);
    }
  }

  public record MufgSetupInfo(
      List<AccountResult> eligibleAccounts,
      List<BankImportRule> availableRules,
      List<BankImportRuleTemplate> availableTemplates,
      boolean ready) {}

  public record MufgCommitItemRequest(
      String rowId,
      String sourceRowHash,
      String type,
      UUID categoryId,
      UUID targetAccountId,
      String notes,
      MufgCsvPreviewItem.BankFields bankFields) {}
}
