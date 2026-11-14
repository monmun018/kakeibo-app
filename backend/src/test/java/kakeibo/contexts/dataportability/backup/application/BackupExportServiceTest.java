package kakeibo.contexts.dataportability.backup.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.UUID;
import kakeibo.contexts.dataportability.shared.domain.ExportFormat;
import kakeibo.contexts.dataportability.shared.domain.ExportJob;
import kakeibo.contexts.dataportability.shared.domain.ExportJobRepository;
import kakeibo.contexts.dataportability.shared.domain.ExportStatus;
import kakeibo.contexts.dataportability.shared.domain.ExportType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class BackupExportServiceTest {

    @Test
    @DisplayName("Should queue full backup export job with JSON_ZIP format")
    void shouldQueueBackupJob() {
        ExportJobRepository repo = mock(ExportJobRepository.class);
        when(repo.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        BackupExportService service = new BackupExportService(repo);
        UUID userId = UUID.randomUUID();

        ExportJob job = service.queueBackup(userId);

        assertThat(job.userId()).isEqualTo(userId);
        assertThat(job.exportType()).isEqualTo(ExportType.BACKUP);
        assertThat(job.format()).isEqualTo(ExportFormat.JSON_ZIP);
        assertThat(job.status()).isEqualTo(ExportStatus.QUEUED);

        ArgumentCaptor<ExportJob> captor = ArgumentCaptor.forClass(ExportJob.class);
        verify(repo).save(captor.capture());
        assertThat(captor.getValue().exportType()).isEqualTo(ExportType.BACKUP);
    }
}
