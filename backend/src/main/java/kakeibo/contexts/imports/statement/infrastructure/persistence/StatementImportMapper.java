package kakeibo.contexts.imports.statement.infrastructure.persistence;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import kakeibo.contexts.imports.statement.application.StatementImportCommandService.ImportItemResult;
import kakeibo.contexts.imports.statement.application.StatementImportCommandService.ImportMetadata;
import kakeibo.contexts.imports.statement.application.StatementImportCommandService.ImportPreviewResult;
import kakeibo.contexts.imports.statement.application.StatementImportCommandService.ImportStats;
import kakeibo.contexts.imports.statement.application.StatementImportCommandService.ImportWarningResult;
import kakeibo.contexts.imports.statement.application.StatementImportSessionRepository.NewSession;
import kakeibo.contexts.imports.statement.application.StatementImportSessionRepository.StoredSession;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/** Maps storage-neutral Statement Import sessions to and from their JPA JSON representation. */
@Component
public final class StatementImportMapper {

    private final ObjectMapper objectMapper;

    /** Creates the mapper with the application's configured JSON codec. */
    public StatementImportMapper(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /** Creates a new 24-hour persistence entity from an application preview. */
    TransactionImportSessionEntity newEntity(NewSession session) {
        ImportPreviewResult preview = session.preview();
        TransactionImportSessionEntity entity = new TransactionImportSessionEntity();
        entity.setUserId(session.userId());
        entity.setParserVersion(preview.parserVersion());
        entity.setProfile(session.profile());
        entity.setMetadataJson(writeJson(preview.metadata()));
        entity.setItemsJson(writeJson(preview.items()));
        entity.setWarningsJson(writeJson(preview.warnings()));
        entity.setStatsJson(writeJson(preview.stats()));
        entity.setRawSha256(hashSha256(session.rawBytes()));
        OffsetDateTime createdAt = OffsetDateTime.now(ZoneId.systemDefault());
        entity.setCreatedAt(createdAt);
        entity.setExpiresAt(createdAt.plusHours(24));
        return entity;
    }

    /** Restores a persistence row to the application session shape. */
    StoredSession toStoredSession(TransactionImportSessionEntity session) {
        try {
            ImportMetadata metadata =
                    objectMapper.readValue(session.getMetadataJson(), ImportMetadata.class);
            List<ImportItemResult> items =
                    objectMapper.readValue(
                            session.getItemsJson(), new TypeReference<List<ImportItemResult>>() {});
            List<ImportWarningResult> warnings =
                    objectMapper.readValue(
                            session.getWarningsJson(), new TypeReference<List<ImportWarningResult>>() {});
            ImportStats stats = objectMapper.readValue(session.getStatsJson(), ImportStats.class);
            ImportPreviewResult preview =
                    new ImportPreviewResult(
                            session.getId(), session.getParserVersion(), metadata, stats, items, warnings);
            return new StoredSession(
                    session.getId(),
                    session.getAccountId(),
                    session.getParserVersion(),
                    session.getProfile(),
                    session.getCreatedAt(),
                    session.getExpiresAt(),
                    preview);
        } catch (JacksonException ex) {
            throw new IllegalStateException("Failed to restore preview session");
        }
    }

    /** Serializes one preview component while hiding codec exceptions from application callers. */
    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JacksonException ex) {
            throw new IllegalStateException("Failed to persist import session");
        }
    }

    /** Fingerprints the uploaded bytes without retaining the source document. */
    private String hashSha256(byte[] data) {
        try {
            java.security.MessageDigest digest = java.security.MessageDigest.getInstance("SHA-256");
            byte[] hashed = digest.digest(data);
            StringBuilder result = new StringBuilder();
            for (byte value : hashed) {
                result.append(String.format("%02x", value));
            }
            return result.toString();
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is unavailable", ex);
        }
    }
}
