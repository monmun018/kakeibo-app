package com.example.kakeibo.contexts.imports.infrastructure.external;

import com.example.kakeibo.contexts.identity.infrastructure.persistence.UserEntity;
import com.example.kakeibo.contexts.imports.ParseOptions;
import com.example.kakeibo.contexts.imports.ParseResult;
import com.example.kakeibo.contexts.imports.ParseWarning;
import com.example.kakeibo.contexts.imports.ParsedTransaction;
import com.example.kakeibo.contexts.imports.StatementMetadata;
import com.example.kakeibo.contexts.imports.application.TransactionImportApplicationService.ImportHistoryItemResult;
import com.example.kakeibo.contexts.imports.application.TransactionImportApplicationService.ImportItemResult;
import com.example.kakeibo.contexts.imports.application.TransactionImportApplicationService.ImportMetadata;
import com.example.kakeibo.contexts.imports.application.TransactionImportApplicationService.ImportPreviewResult;
import com.example.kakeibo.contexts.imports.application.TransactionImportApplicationService.ImportStats;
import com.example.kakeibo.contexts.imports.application.TransactionImportApplicationService.ImportWarningResult;
import com.example.kakeibo.contexts.transactions.infrastructure.persistence.TransactionImportSessionEntity;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
class ImportSessionMapper {

    private final ObjectMapper objectMapper;

    ImportSessionMapper(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    List<ImportWarningResult> mapWarnings(List<ParseWarning> warnings) {
        List<ImportWarningResult> result = new ArrayList<>();
        for (ParseWarning warning : warnings) {
            result.add(new ImportWarningResult(
                    warning.code() != null ? warning.code().name() : null,
                    warning.message(),
                    warning.rowIndex(),
                    warning.rawLine()));
        }
        return result;
    }

    List<ImportItemResult> mapItems(List<ParsedTransaction> parsed) {
        List<ImportItemResult> items = new ArrayList<>();
        for (int i = 0; i < parsed.size(); i++) {
            ParsedTransaction txn = parsed.get(i);
            items.add(new ImportItemResult(
                    "row-" + i,
                    txn.txnDate(),
                    txn.description(),
                    txn.amountSigned(),
                    txn.currency(),
                    txn.type() != null ? txn.type().name() : null,
                    txn.runningBalance(),
                    txn.rawLine()));
        }
        return items;
    }

    ImportMetadata mapMetadata(StatementMetadata metadata) {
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

    ImportStats mapStats(com.example.kakeibo.contexts.imports.ParseStats stats, int warningsCount) {
        return new ImportStats(stats.pageCount(), stats.rawLines(), stats.bodyLines(), stats.parsedRows(), warningsCount);
    }

    TransactionImportSessionEntity newSession(
            UserEntity user,
            ParseOptions options,
            ParseResult result,
            ImportMetadata metadata,
            List<ImportItemResult> items,
            List<ImportWarningResult> warnings,
            ImportStats stats,
            byte[] rawBytes) {
        TransactionImportSessionEntity entity = new TransactionImportSessionEntity();
        entity.setUser(user);
        entity.setParserVersion(result.parserVersion());
        entity.setProfile(options.profileHint());
        entity.setMetadataJson(writeJson(metadata));
        entity.setItemsJson(writeJson(items));
        entity.setWarningsJson(writeJson(warnings));
        entity.setStatsJson(writeJson(stats));
        entity.setRawSha256(hashSha256(rawBytes));
        OffsetDateTime createdAt = OffsetDateTime.now(ZoneId.systemDefault());
        entity.setCreatedAt(createdAt);
        entity.setExpiresAt(createdAt.plusHours(24));
        return entity;
    }

    ImportPreviewResult restorePreview(TransactionImportSessionEntity session) {
        try {
            ImportMetadata metadata = objectMapper.readValue(session.getMetadataJson(), ImportMetadata.class);
            List<ImportItemResult> items = objectMapper.readValue(
                    session.getItemsJson(), new TypeReference<List<ImportItemResult>>() {});
            List<ImportWarningResult> warnings = objectMapper.readValue(
                    session.getWarningsJson(), new TypeReference<List<ImportWarningResult>>() {});
            ImportStats stats = objectMapper.readValue(session.getStatsJson(), ImportStats.class);
            return new ImportPreviewResult(session.getId(), session.getParserVersion(), metadata, stats, items, warnings);
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to restore preview session");
        }
    }

    ImportHistoryItemResult toHistoryItem(TransactionImportSessionEntity session) {
        try {
            ImportMetadata metadata = objectMapper.readValue(session.getMetadataJson(), ImportMetadata.class);
            ImportStats stats = objectMapper.readValue(session.getStatsJson(), ImportStats.class);
            UUID accountId = session.getAccount() != null ? session.getAccount().getId() : null;
            return new ImportHistoryItemResult(
                    session.getId(),
                    session.getParserVersion(),
                    session.getProfile(),
                    accountId,
                    metadata.rawTitle(),
                    metadata.currency(),
                    stats.parsedRows(),
                    stats.warningsCount(),
                    session.getCreatedAt(),
                    session.getExpiresAt());
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to read import history session");
        }
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to persist import session");
        }
    }

    private String hashSha256(byte[] data) {
        try {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(data);
            StringBuilder sb = new StringBuilder();
            for (byte b : digest) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception ex) {
            return null;
        }
    }
}
