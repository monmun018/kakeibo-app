package kakeibo.contexts.imports.statement.application;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import kakeibo.contexts.identity.user.application.IdentityUserDirectory;
import kakeibo.contexts.imports.statement.application.StatementImportSessionRepository.NewSession;
import kakeibo.contexts.imports.statement.application.StatementImportSessionRepository.StoredSession;
import kakeibo.contexts.imports.statement.domain.ParseOptions;
import kakeibo.contexts.imports.statement.domain.ParseResult;
import kakeibo.contexts.imports.statement.domain.ParseWarning;
import kakeibo.contexts.imports.statement.domain.ParsedTransaction;
import kakeibo.contexts.imports.statement.domain.StatementMetadata;
import kakeibo.contexts.ledger.transaction.application.ImportedTransactionTargetResolver;
import kakeibo.contexts.ledger.transaction.application.ImportedTransactionTargetResolver.ImportedTransactionTarget;
import kakeibo.sharedkernel.application.NotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Coordinates Statement Import preview creation and accepted-row commits. */
@Service
public class StatementImportCommandService {

    private final IdentityUserDirectory identityUsers;
    private final StatementParser parser;
    private final StatementImportSessionRepository sessions;
    private final ImportedTransactionTargetResolver targets;
    private final StatementImportCommitter committer;

    /** Creates the command boundary from identity, parser, session, and Ledger capabilities. */
    public StatementImportCommandService(
            IdentityUserDirectory identityUsers,
            StatementParser parser,
            StatementImportSessionRepository sessions,
            ImportedTransactionTargetResolver targets,
            StatementImportCommitter committer) {
        this.identityUsers = identityUsers;
        this.parser = parser;
        this.sessions = sessions;
        this.targets = targets;
        this.committer = committer;
    }

    /** Parses and retains a user-owned PDF preview for 24-hour review. */
    @Transactional
    public ImportPreviewResult preview(PreviewImportCommand command) {
        ImportSourceFile file = command.file();
        validateFile(file);
        identityUsers
                .findUserById(command.userId())
                .orElseThrow(() -> new NotFoundException("User not found"));

        ParseOptions options = buildOptions(command);
        ParseResult result =
                parser.parse(new ByteArrayInputStream(file.bytes()), file.fileName(), options);
        List<ImportWarningResult> warnings = mapWarnings(result.warnings());
        ImportPreviewResult preview =
                new ImportPreviewResult(
                        null,
                        result.parserVersion(),
                        mapMetadata(result.statementMetadata()),
                        mapStats(result.stats(), warnings.size()),
                        mapItems(result.items()),
                        warnings);
        StoredSession saved =
                sessions.save(
                        new NewSession(command.userId(), options.profileHint(), preview, file.bytes()));
        return saved.preview();
    }

    /** Commits accepted preview rows to Ledger and records the chosen account on the session. */
    @Transactional
    public ImportCommitResult commit(CommitImportCommand command) {
        if (command.previewId() == null) {
            throw new IllegalArgumentException("previewId is required");
        }
        StoredSession session =
                sessions
                        .findActive(command.previewId(), command.userId(), OffsetDateTime.now())
                        .orElseThrow(() -> new NotFoundException("Preview not found or expired"));
        ImportedTransactionTarget target =
                targets.resolve(command.userId(), command.accountId(), command.categoryId());

        ImportCommitResult result = committer.commit(command, session.preview(), target);
        sessions.assignAccount(session.id(), command.userId(), target.accountId());
        return result;
    }

    /** Rejects empty uploads and non-PDF content types before invoking extraction. */
    private void validateFile(ImportSourceFile file) {
        if (file == null || file.bytes() == null || file.bytes().length == 0) {
            throw new IllegalArgumentException("File is required");
        }
        if (file.contentType() != null
                && !file.contentType().toLowerCase(Locale.ROOT).contains("pdf")) {
            throw new IllegalArgumentException("Only PDF uploads are allowed");
        }
    }

    /** Applies optional request overrides without weakening the parser's established limits. */
    private ParseOptions buildOptions(PreviewImportCommand command) {
        ParseOptions defaults = ParseOptions.defaults();
        Locale locale =
                command.locale() != null && !command.locale().isBlank()
                        ? Locale.forLanguageTag(command.locale())
                        : defaults.locale();
        String currency =
                command.defaultCurrency() != null && !command.defaultCurrency().isBlank()
                        ? command.defaultCurrency().toUpperCase(Locale.ROOT)
                        : defaults.defaultCurrency();
        boolean strictHeader =
                command.strictHeaderMatch() != null
                        ? command.strictHeaderMatch()
                        : defaults.strictHeaderMatch();
        boolean allowBalance =
                command.allowBalanceColumn() != null
                        ? command.allowBalanceColumn()
                        : defaults.allowBalanceColumn();
        String profile =
                command.profileHint() != null && !command.profileHint().isBlank()
                        ? command.profileHint().toUpperCase(Locale.ROOT)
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

    /** Converts parser warnings to the stable application/API shape. */
    private List<ImportWarningResult> mapWarnings(List<ParseWarning> warnings) {
        List<ImportWarningResult> result = new ArrayList<>();
        for (ParseWarning warning : warnings) {
            result.add(
                    new ImportWarningResult(
                            warning.code() != null ? warning.code().name() : null,
                            warning.message(),
                            warning.rowIndex(),
                            warning.rawLine()));
        }
        return result;
    }

    /** Assigns deterministic preview row identities while retaining every parser field. */
    private List<ImportItemResult> mapItems(List<ParsedTransaction> parsed) {
        List<ImportItemResult> items = new ArrayList<>();
        for (int i = 0; i < parsed.size(); i++) {
            ParsedTransaction transaction = parsed.get(i);
            items.add(
                    new ImportItemResult(
                            "row-" + i,
                            transaction.txnDate(),
                            transaction.description(),
                            transaction.amountSigned(),
                            transaction.currency(),
                            transaction.type() != null ? transaction.type().name() : null,
                            transaction.runningBalance(),
                            transaction.rawLine()));
        }
        return items;
    }

    /** Maps nullable parser metadata to the non-null preview metadata envelope. */
    private ImportMetadata mapMetadata(StatementMetadata metadata) {
        if (metadata == null) {
            return new ImportMetadata(null, null, null, null, null);
        }
        return new ImportMetadata(
                metadata.accountLast4(),
                metadata.currency(),
                metadata.periodFrom(),
                metadata.periodTo(),
                metadata.rawTitle());
    }

    /** Preserves parser counters while deriving the externally reported warning count. */
    private ImportStats mapStats(
            kakeibo.contexts.imports.statement.domain.ParseStats stats, int warningsCount) {
        return new ImportStats(
                stats.pageCount(), stats.rawLines(), stats.bodyLines(), stats.parsedRows(), warningsCount);
    }

    /** Carries the uploaded file independently of web-framework multipart types. */
    public record ImportSourceFile(String fileName, String contentType, byte[] bytes) {}

    /** Identifies a preview request and its optional parsing overrides. */
    public record PreviewImportCommand(
            UUID userId,
            ImportSourceFile file,
            String profileHint,
            String locale,
            String defaultCurrency,
            Boolean strictHeaderMatch,
            Boolean allowBalanceColumn) {}

    /** Identifies the reviewed rows and Ledger classifications accepted for commit. */
    public record CommitImportCommand(
            UUID userId,
            UUID previewId,
            UUID accountId,
            UUID categoryId,
            String noteTemplate,
            String dedupeStrategy,
            List<String> selectedRowIds,
            String idempotencyKey) {}

    /** Carries the statement metadata exposed during preview and history reads. */
    public record ImportMetadata(
            String accountLast4,
            String currency,
            LocalDate periodFrom,
            LocalDate periodTo,
            String rawTitle) {}

    /** Carries parser counters exposed during preview and history reads. */
    public record ImportStats(
            int pageCount, int rawLines, int bodyLines, int parsedRows, int warningsCount) {}

    /** Carries one reviewable normalized statement row. */
    public record ImportItemResult(
            String id,
            LocalDate txnDate,
            String description,
            BigDecimal amountSigned,
            String currency,
            String type,
            BigDecimal runningBalance,
            String rawLine) {}

    /** Carries one recoverable parser warning in stable response form. */
    public record ImportWarningResult(String code, String message, int rowIndex, String rawLine) {}

    /** Carries a retained statement preview. */
    public record ImportPreviewResult(
            UUID previewId,
            String parserVersion,
            ImportMetadata metadata,
            ImportStats stats,
            List<ImportItemResult> items,
            List<ImportWarningResult> warnings) {}

    /** Explains why one selected row was not committed. */
    public record SkippedReasonResult(String rowId, String reason) {}

    /** Summarizes created, skipped, and warning counts after commit. */
    public record ImportCommitResult(
            int created, int skipped, int warnings, List<SkippedReasonResult> skippedReasons) {}
}
