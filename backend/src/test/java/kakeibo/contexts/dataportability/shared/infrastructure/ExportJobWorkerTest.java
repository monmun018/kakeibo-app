package kakeibo.contexts.dataportability.shared.infrastructure;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import kakeibo.contexts.dataportability.backup.domain.BackupManifest;
import kakeibo.contexts.dataportability.backup.infrastructure.JsonBackupWriter;
import kakeibo.contexts.dataportability.csv.infrastructure.CsvTransactionWriter;
import kakeibo.contexts.dataportability.csv.infrastructure.XlsxTransactionWriter;
import kakeibo.contexts.dataportability.shared.application.ExportJobCompletionService;
import kakeibo.contexts.dataportability.shared.domain.ExportFormat;
import kakeibo.contexts.dataportability.shared.domain.ExportJob;
import kakeibo.contexts.dataportability.shared.domain.ExportJobRepository;
import kakeibo.contexts.dataportability.shared.domain.ExportScope;
import kakeibo.contexts.dataportability.shared.domain.ExportStatus;
import kakeibo.contexts.dataportability.shared.domain.ExportType;
import kakeibo.contexts.ledger.account.application.AccountQueryService;
import kakeibo.contexts.ledger.category.application.CategoryQueryService;
import kakeibo.contexts.ledger.transaction.application.TransactionQueryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.ObjectMapper;

/** Tests ExportJobWorker execution delegating terminal DB state to ExportJobCompletionService. */
@ExtendWith(MockitoExtension.class)
class ExportJobWorkerTest {

    private static final UUID JOB_ID = UUID.fromString("00000000-0000-7000-8000-000000000020");
    private static final UUID USER_ID = UUID.fromString("00000000-0000-7000-8000-000000000021");
    private static final OffsetDateTime NOW =
            OffsetDateTime.of(2026, 8, 30, 10, 0, 0, 0, ZoneOffset.UTC);

    @Mock private ExportJobRepository exportJobs;
    @Mock private ExportJobCompletionService completionService;
    @Mock private ExportFileStorage fileStorage;
    @Mock private TransactionQueryService transactionQueries;
    @Mock private AccountQueryService accountQueries;
    @Mock private CategoryQueryService categoryQueries;
    @Mock private CsvTransactionWriter csvWriter;
    @Mock private XlsxTransactionWriter xlsxWriter;
    @Mock private JsonBackupWriter backupWriter;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private ExportJobWorker worker;

    @BeforeEach
    void setUp() {
        worker =
                new ExportJobWorker(
                        exportJobs,
                        completionService,
                        fileStorage,
                        transactionQueries,
                        accountQueries,
                        categoryQueries,
                        csvWriter,
                        xlsxWriter,
                        backupWriter,
                        objectMapper);
    }

    @Test
    void executesTransactionExportAndDelegatesCompletionToService() throws Exception {
        ExportJob job = createJob(ExportType.TRANSACTIONS, ExportFormat.CSV);
        Path targetPath = Path.of("/exports/transactions.csv");
        when(fileStorage.resolvePath(JOB_ID, "transactions.csv")).thenReturn(targetPath);
        when(fileStorage.openOutputStream(targetPath)).thenReturn(new ByteArrayOutputStream());
        when(accountQueries.listByUser(any())).thenReturn(List.of());
        when(categoryQueries.listByUser(any())).thenReturn(List.of());
        when(csvWriter.write(any(), any(), any(), any(), any())).thenReturn(15);
        when(fileStorage.getFileSize(targetPath.toString())).thenReturn(1024L);

        worker.processSingleJob(job);

        verify(completionService)
                .complete(
                        eq(JOB_ID), eq(targetPath.toString()), eq(1024L), eq(15), any(OffsetDateTime.class));
        verify(completionService, never()).fail(any(), any(), any());
    }

    @Test
    void executesBackupExportAndDelegatesCompletionToService() throws Exception {
        ExportJob job = createJob(ExportType.BACKUP, ExportFormat.JSON_ZIP);
        Path targetPath = Path.of("/exports/backup.zip");
        when(fileStorage.resolvePath(JOB_ID, "kakeibo-backup-" + JOB_ID + ".zip"))
                .thenReturn(targetPath);
        when(fileStorage.openOutputStream(targetPath)).thenReturn(new ByteArrayOutputStream());
        BackupManifest manifest = mock(BackupManifest.class);
        when(manifest.totalEntities()).thenReturn(150);
        when(backupWriter.write(eq(USER_ID), any(OutputStream.class))).thenReturn(manifest);
        when(fileStorage.getFileSize(targetPath.toString())).thenReturn(4096L);

        worker.processSingleJob(job);

        verify(completionService)
                .complete(
                        eq(JOB_ID), eq(targetPath.toString()), eq(4096L), eq(150), any(OffsetDateTime.class));
        verify(completionService, never()).fail(any(), any(), any());
    }

    @Test
    void delegatesFailureToCompletionServiceWhenExceptionOccurs() throws Exception {
        ExportJob job = createJob(ExportType.TRANSACTIONS, ExportFormat.CSV);
        Path targetPath = Path.of("/exports/transactions.csv");
        when(fileStorage.resolvePath(JOB_ID, "transactions.csv")).thenReturn(targetPath);
        when(fileStorage.openOutputStream(targetPath))
                .thenThrow(new RuntimeException("Storage unavailable"));

        worker.processSingleJob(job);

        verify(completionService)
                .fail(eq(JOB_ID), eq("Storage unavailable"), any(OffsetDateTime.class));
        verify(completionService, never()).complete(any(), any(), anyLong(), anyInt(), any());
    }

    private ExportJob createJob(ExportType type, ExportFormat format) {
        return new ExportJob(
                JOB_ID,
                USER_ID,
                type,
                format,
                ExportScope.ALL,
                "{}",
                ExportStatus.PROCESSING,
                null,
                null,
                null,
                null,
                NOW.minusMinutes(1),
                null,
                NOW.plusDays(7),
                NOW.minusMinutes(2));
    }
}
