package kakeibo.contexts.dataportability.csv.application;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.dataportability.csv.domain.CsvImportSession;
import kakeibo.contexts.dataportability.csv.domain.CsvImportSessionRepository;
import kakeibo.contexts.dataportability.shared.infrastructure.ExportFileStorage;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Serves read-only queries on CSV import sessions and allows downloading error reports. */
@Service
public class CsvImportQueryService {

    // Shortened UUID prefix length used in generated error-report download filenames.
    private static final int DOWNLOAD_ID_PREFIX_LENGTH = 8;

    private final CsvImportSessionRepository importSessions;
    private final ExportFileStorage fileStorage;

    /** Constructs the CSV import query boundary. */
    public CsvImportQueryService(
            CsvImportSessionRepository importSessions, ExportFileStorage fileStorage) {
        this.importSessions = importSessions;
        this.fileStorage = fileStorage;
    }

    /** Retrieves a specific session owned by the authenticated user. */
    @Transactional(readOnly = true)
    public Optional<CsvImportSession> getSession(UUID userId, UUID sessionId) {
        return importSessions.findByIdAndUserId(sessionId, userId);
    }

    /** Lists the most recent CSV import sessions for the user. */
    @Transactional(readOnly = true)
    public List<CsvImportSession> listHistory(UUID userId, int limit) {
        int boundedLimit = Math.max(1, Math.min(limit, 50));
        return importSessions.findByUserId(userId, boundedLimit);
    }

    /** Opens an input stream for downloading the session's error report CSV. */
    @Transactional(readOnly = true)
    public ErrorReportDownloadResult downloadErrorReport(UUID userId, UUID sessionId)
            throws IOException {
        CsvImportSession session =
                importSessions
                        .findByIdAndUserId(sessionId, userId)
                        .orElseThrow(
                                () -> new IllegalArgumentException("Import session not found: " + sessionId));

        if (session.errorReportPath() == null || session.errorReportPath().isBlank()) {
            throw new IllegalStateException("No error report exists for this session.");
        }

        InputStream inputStream = fileStorage.openInputStream(session.errorReportPath());
        String filename =
                "import_errors_"
                        + sessionId.toString().substring(0, DOWNLOAD_ID_PREFIX_LENGTH)
                        + ".csv";
        long sizeBytes = fileStorage.getFileSize(session.errorReportPath());

        return new ErrorReportDownloadResult(
                inputStream, filename, "text/csv; charset=UTF-8", sizeBytes);
    }

    /** Carries data needed to stream an error report file download. */
    public record ErrorReportDownloadResult(
            InputStream inputStream, String filename, String mediaType, long fileSizeBytes) {}
}
