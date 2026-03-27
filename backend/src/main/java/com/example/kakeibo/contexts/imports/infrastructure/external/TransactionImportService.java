package com.example.kakeibo.contexts.imports.infrastructure.external;

import com.example.kakeibo.api.error.NotFoundException;
import com.example.kakeibo.contexts.accounts.infrastructure.persistence.AccountEntity;
import com.example.kakeibo.contexts.accounts.infrastructure.persistence.AccountRepository;
import com.example.kakeibo.contexts.categories.infrastructure.persistence.CategoryEntity;
import com.example.kakeibo.contexts.categories.infrastructure.persistence.CategoryRepository;
import com.example.kakeibo.contexts.identity.infrastructure.persistence.UserEntity;
import com.example.kakeibo.contexts.identity.infrastructure.persistence.UserRepository;
import com.example.kakeibo.contexts.imports.MobilePdfUtils;
import com.example.kakeibo.contexts.imports.ParseOptions;
import com.example.kakeibo.contexts.imports.ParseResult;
import com.example.kakeibo.contexts.imports.application.TransactionImportApplicationService.CommitImportCommand;
import com.example.kakeibo.contexts.imports.application.TransactionImportApplicationService.ImportCommitResult;
import com.example.kakeibo.contexts.imports.application.TransactionImportApplicationService.ImportHistoryDetailQuery;
import com.example.kakeibo.contexts.imports.application.TransactionImportApplicationService.ImportHistoryDetailResult;
import com.example.kakeibo.contexts.imports.application.TransactionImportApplicationService.ImportHistoryItemResult;
import com.example.kakeibo.contexts.imports.application.TransactionImportApplicationService.ImportHistoryQuery;
import com.example.kakeibo.contexts.imports.application.TransactionImportApplicationService.ImportHistoryResult;
import com.example.kakeibo.contexts.imports.application.TransactionImportApplicationService.ImportItemResult;
import com.example.kakeibo.contexts.imports.application.TransactionImportApplicationService.ImportMetadata;
import com.example.kakeibo.contexts.imports.application.TransactionImportApplicationService.ImportPreviewResult;
import com.example.kakeibo.contexts.imports.application.TransactionImportApplicationService.ImportSourceFile;
import com.example.kakeibo.contexts.imports.application.TransactionImportApplicationService.ImportStats;
import com.example.kakeibo.contexts.imports.application.TransactionImportApplicationService.ImportWarningResult;
import com.example.kakeibo.contexts.imports.application.TransactionImportApplicationService.PreviewImportCommand;
import com.example.kakeibo.contexts.imports.application.port.ImportWorkflowPort;
import com.example.kakeibo.contexts.transactions.infrastructure.persistence.TransactionImportSessionEntity;
import com.example.kakeibo.contexts.transactions.infrastructure.persistence.TransactionImportSessionRepository;
import java.io.ByteArrayInputStream;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TransactionImportService implements ImportWorkflowPort {

    private final TransactionImportSessionRepository sessionRepository;
    private final UserRepository userRepository;
    private final AccountRepository accountRepository;
    private final CategoryRepository categoryRepository;
    private final ImportSessionMapper importSessionMapper;
    private final ImportCommitProcessor importCommitProcessor;

    public TransactionImportService(
            TransactionImportSessionRepository sessionRepository,
            UserRepository userRepository,
            AccountRepository accountRepository,
            CategoryRepository categoryRepository,
            ImportSessionMapper importSessionMapper,
            ImportCommitProcessor importCommitProcessor) {
        this.sessionRepository = sessionRepository;
        this.userRepository = userRepository;
        this.accountRepository = accountRepository;
        this.categoryRepository = categoryRepository;
        this.importSessionMapper = importSessionMapper;
        this.importCommitProcessor = importCommitProcessor;
    }

    @Override
    @Transactional
    public ImportPreviewResult preview(PreviewImportCommand command) {
        ImportSourceFile file = command.file();
        validateFile(file);
        UserEntity user = userRepository.findById(command.userId()).orElseThrow(() -> new NotFoundException("User not found"));

        ParseOptions options = buildOptions(
                command.profileHint(),
                command.locale(),
                command.defaultCurrency(),
                command.strictHeaderMatch(),
                command.allowBalanceColumn());
        ParseResult result = MobilePdfUtils.parse(new ByteArrayInputStream(file.bytes()), file.fileName(), options);

        List<ImportWarningResult> warnings = importSessionMapper.mapWarnings(result.warnings());
        List<ImportItemResult> items = importSessionMapper.mapItems(result.items());
        ImportMetadata metadata = importSessionMapper.mapMetadata(result.statementMetadata());
        ImportStats stats = importSessionMapper.mapStats(result.stats(), warnings.size());

        TransactionImportSessionEntity saved = sessionRepository.save(
                importSessionMapper.newSession(user, options, result, metadata, items, warnings, stats, file.bytes()));
        return new ImportPreviewResult(saved.getId(), result.parserVersion(), metadata, stats, items, warnings);
    }

    @Override
    @Transactional
    public ImportCommitResult commit(CommitImportCommand command) {
        if (command.previewId() == null) {
            throw new IllegalArgumentException("previewId is required");
        }
        TransactionImportSessionEntity session = sessionRepository
                .findByIdAndUser_IdAndExpiresAtAfter(command.previewId(), command.userId(), OffsetDateTime.now())
                .orElseThrow(() -> new NotFoundException("Preview not found or expired"));

        ImportPreviewResult preview = importSessionMapper.restorePreview(session);
        AccountEntity account =
                accountRepository.findById(command.accountId()).orElseThrow(() -> new NotFoundException("Account not found"));
        if (!account.getUser().getId().equals(command.userId())) {
            throw new NotFoundException("Account not found");
        }

        CategoryEntity category = null;
        if (command.categoryId() != null) {
            category = categoryRepository.findById(command.categoryId()).orElseThrow(() -> new NotFoundException("Category not found"));
            if (!category.getUser().getId().equals(command.userId())) {
                throw new NotFoundException("Category not found");
            }
        }

        ImportCommitResult result = importCommitProcessor.commit(command, preview, account, category);
        session.setAccount(account);
        sessionRepository.save(session);
        return result;
    }

    @Override
    @Transactional(readOnly = true)
    public ImportHistoryResult history(ImportHistoryQuery query) {
        int safePage = Math.max(query.page(), 0);
        int safeSize = Math.min(Math.max(query.size(), 1), 100);
        Page<TransactionImportSessionEntity> resultPage =
                sessionRepository.findByUser_IdOrderByCreatedAtDesc(query.userId(), PageRequest.of(safePage, safeSize));
        List<ImportHistoryItemResult> items = resultPage.getContent().stream().map(importSessionMapper::toHistoryItem).toList();
        return new ImportHistoryResult(items, resultPage.getNumber(), resultPage.getSize(), resultPage.getTotalElements());
    }

    @Override
    @Transactional(readOnly = true)
    public ImportHistoryDetailResult historyDetail(ImportHistoryDetailQuery query) {
        TransactionImportSessionEntity session = sessionRepository
                .findByIdAndUser_Id(query.sessionId(), query.userId())
                .orElseThrow(() -> new NotFoundException("Import history record not found"));
        ImportPreviewResult preview = importSessionMapper.restorePreview(session);
        UUID accountId = session.getAccount() != null ? session.getAccount().getId() : null;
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
        if (file.contentType() != null && !file.contentType().toLowerCase(Locale.ROOT).contains("pdf")) {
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
        java.util.Locale locale = localeTag != null && !localeTag.isBlank()
                ? java.util.Locale.forLanguageTag(localeTag)
                : defaults.locale();
        String currency = defaultCurrency != null && !defaultCurrency.isBlank()
                ? defaultCurrency.toUpperCase(Locale.ROOT)
                : defaults.defaultCurrency();
        boolean strictHeader = strictHeaderMatch != null ? strictHeaderMatch : defaults.strictHeaderMatch();
        boolean allowBalance = allowBalanceColumn != null ? allowBalanceColumn : defaults.allowBalanceColumn();
        String profile = profileHint != null && !profileHint.isBlank()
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
