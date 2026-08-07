package kakeibo.contexts.imports.infrastructure.external;

import java.io.ByteArrayInputStream;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import kakeibo.contexts.identity.application.port.IdentityUserAccessPort;
import kakeibo.contexts.imports.MobilePdfUtils;
import kakeibo.contexts.imports.ParseOptions;
import kakeibo.contexts.imports.ParseResult;
import kakeibo.contexts.imports.application.TransactionImportApplicationService.CommitImportCommand;
import kakeibo.contexts.imports.application.TransactionImportApplicationService.ImportCommitResult;
import kakeibo.contexts.imports.application.TransactionImportApplicationService.ImportHistoryDetailQuery;
import kakeibo.contexts.imports.application.TransactionImportApplicationService.ImportHistoryDetailResult;
import kakeibo.contexts.imports.application.TransactionImportApplicationService.ImportHistoryItemResult;
import kakeibo.contexts.imports.application.TransactionImportApplicationService.ImportHistoryQuery;
import kakeibo.contexts.imports.application.TransactionImportApplicationService.ImportHistoryResult;
import kakeibo.contexts.imports.application.TransactionImportApplicationService.ImportItemResult;
import kakeibo.contexts.imports.application.TransactionImportApplicationService.ImportMetadata;
import kakeibo.contexts.imports.application.TransactionImportApplicationService.ImportPreviewResult;
import kakeibo.contexts.imports.application.TransactionImportApplicationService.ImportSourceFile;
import kakeibo.contexts.imports.application.TransactionImportApplicationService.ImportStats;
import kakeibo.contexts.imports.application.TransactionImportApplicationService.ImportWarningResult;
import kakeibo.contexts.imports.application.TransactionImportApplicationService.PreviewImportCommand;
import kakeibo.contexts.imports.application.port.ImportWorkflowPort;
import kakeibo.contexts.imports.persistence.TransactionImportSessionEntity;
import kakeibo.contexts.imports.persistence.TransactionImportSessionRepository;
import kakeibo.contexts.ledger.transaction.application.port.TransactionAccountPort;
import kakeibo.contexts.ledger.transaction.application.port.TransactionAccountPort.AccountRef;
import kakeibo.contexts.ledger.transaction.application.port.TransactionCategoryPort;
import kakeibo.contexts.ledger.transaction.application.port.TransactionCategoryPort.OwnedCategory;
import kakeibo.sharedkernel.application.NotFoundException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TransactionImportService implements ImportWorkflowPort {

  private final TransactionImportSessionRepository sessionRepository;
  private final IdentityUserAccessPort identityUsers;
  private final TransactionAccountPort accounts;
  private final TransactionCategoryPort categories;
  private final ImportSessionMapper importSessionMapper;
  private final ImportCommitProcessor importCommitProcessor;

  public TransactionImportService(
      TransactionImportSessionRepository sessionRepository,
      IdentityUserAccessPort identityUsers,
      TransactionAccountPort accounts,
      TransactionCategoryPort categories,
      ImportSessionMapper importSessionMapper,
      ImportCommitProcessor importCommitProcessor) {
    this.sessionRepository = sessionRepository;
    this.identityUsers = identityUsers;
    this.accounts = accounts;
    this.categories = categories;
    this.importSessionMapper = importSessionMapper;
    this.importCommitProcessor = importCommitProcessor;
  }

  @Override
  @Transactional
  public ImportPreviewResult preview(PreviewImportCommand command) {
    ImportSourceFile file = command.file();
    validateFile(file);
    identityUsers
        .findById(command.userId())
        .orElseThrow(() -> new NotFoundException("User not found"));

    ParseOptions options =
        buildOptions(
            command.profileHint(),
            command.locale(),
            command.defaultCurrency(),
            command.strictHeaderMatch(),
            command.allowBalanceColumn());
    ParseResult result =
        MobilePdfUtils.parse(new ByteArrayInputStream(file.bytes()), file.fileName(), options);

    List<ImportWarningResult> warnings = importSessionMapper.mapWarnings(result.warnings());
    List<ImportItemResult> items = importSessionMapper.mapItems(result.items());
    ImportMetadata metadata = importSessionMapper.mapMetadata(result.statementMetadata());
    ImportStats stats = importSessionMapper.mapStats(result.stats(), warnings.size());

    TransactionImportSessionEntity saved =
        sessionRepository.save(
            importSessionMapper.newSession(
                command.userId(), options, result, metadata, items, warnings, stats, file.bytes()));
    return new ImportPreviewResult(
        saved.getId(), result.parserVersion(), metadata, stats, items, warnings);
  }

  @Override
  @Transactional
  public ImportCommitResult commit(CommitImportCommand command) {
    if (command.previewId() == null) {
      throw new IllegalArgumentException("previewId is required");
    }
    TransactionImportSessionEntity session =
        sessionRepository
            .findByIdAndUserIdAndExpiresAtAfter(
                command.previewId(), command.userId(), OffsetDateTime.now())
            .orElseThrow(() -> new NotFoundException("Preview not found or expired"));

    ImportPreviewResult preview = importSessionMapper.restorePreview(session);
    AccountRef account =
        accounts.requireOwned(command.userId(), command.accountId(), "Account not found");

    OwnedCategory category = null;
    if (command.categoryId() != null) {
      category = categories.requireOwned(command.userId(), command.categoryId());
    }

    ImportCommitResult result = importCommitProcessor.commit(command, preview, account, category);
    session.setAccountId(account.id());
    sessionRepository.save(session);
    return result;
  }

  @Override
  @Transactional(readOnly = true)
  public ImportHistoryResult history(ImportHistoryQuery query) {
    int safePage = Math.max(query.page(), 0);
    int safeSize = Math.min(Math.max(query.size(), 1), 100);
    Page<TransactionImportSessionEntity> resultPage =
        sessionRepository.findByUserIdOrderByCreatedAtDesc(
            query.userId(), PageRequest.of(safePage, safeSize));
    List<ImportHistoryItemResult> items =
        resultPage.getContent().stream().map(importSessionMapper::toHistoryItem).toList();
    return new ImportHistoryResult(
        items, resultPage.getNumber(), resultPage.getSize(), resultPage.getTotalElements());
  }

  @Override
  @Transactional(readOnly = true)
  public ImportHistoryDetailResult historyDetail(ImportHistoryDetailQuery query) {
    TransactionImportSessionEntity session =
        sessionRepository
            .findByIdAndUserId(query.sessionId(), query.userId())
            .orElseThrow(() -> new NotFoundException("Import history record not found"));
    ImportPreviewResult preview = importSessionMapper.restorePreview(session);
    UUID accountId = session.getAccountId();
    return new ImportHistoryDetailResult(
        session.getId(),
        session.getParserVersion(),
        session.getProfile(),
        accountId,
        session.getCreatedAt(),
        session.getExpiresAt(),
        preview);
  }

  private void validateFile(ImportSourceFile file) {
    if (file == null || file.bytes() == null || file.bytes().length == 0) {
      throw new IllegalArgumentException("File is required");
    }
    if (file.contentType() != null
        && !file.contentType().toLowerCase(Locale.ROOT).contains("pdf")) {
      throw new IllegalArgumentException("Only PDF uploads are allowed");
    }
  }

  private ParseOptions buildOptions(
      String profileHint,
      String localeTag,
      String defaultCurrency,
      Boolean strictHeaderMatch,
      Boolean allowBalanceColumn) {
    ParseOptions defaults = ParseOptions.defaults();
    java.util.Locale locale =
        localeTag != null && !localeTag.isBlank()
            ? java.util.Locale.forLanguageTag(localeTag)
            : defaults.locale();
    String currency =
        defaultCurrency != null && !defaultCurrency.isBlank()
            ? defaultCurrency.toUpperCase(Locale.ROOT)
            : defaults.defaultCurrency();
    boolean strictHeader =
        strictHeaderMatch != null ? strictHeaderMatch : defaults.strictHeaderMatch();
    boolean allowBalance =
        allowBalanceColumn != null ? allowBalanceColumn : defaults.allowBalanceColumn();
    String profile =
        profileHint != null && !profileHint.isBlank()
            ? profileHint.toUpperCase(Locale.ROOT)
            : defaults.profileHint();
    return new ParseOptions(
        defaults.maxBytes(),
        defaults.maxPages(),
        locale,
        defaults.zoneId(),
        currency,
        allowBalance,
        strictHeader,
        defaults.decimalSeparators(),
        defaults.timeBudgetMillis(),
        profile);
  }
}
