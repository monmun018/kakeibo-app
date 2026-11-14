package kakeibo.contexts.dataportability.shared.infrastructure;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Handles local filesystem storage and retrieval of generated export artifacts. */
@Component
public class ExportFileStorage {

    private final Path baseStorageDir;

    /** Initializes the storage directory from configuration. */
    public ExportFileStorage(
            @Value("${kakeibo.export.storage-dir:./runtime/exports}") String storageDir) {
        this.baseStorageDir = Paths.get(storageDir).toAbsolutePath().normalize();
        try {
            Files.createDirectories(this.baseStorageDir);
        } catch (IOException ex) {
            throw new IllegalStateException(
                    "Failed to initialize export storage directory at: " + storageDir, ex);
        }
    }

    /** Resolves and returns the full Path for a specific job and filename. */
    public Path resolvePath(UUID jobId, String filename) {
        return baseStorageDir.resolve(jobId.toString() + "_" + filename);
    }

    /** Opens an OutputStream to write the export payload for a job. */
    public OutputStream openOutputStream(Path targetPath) throws IOException {
        Path parent = targetPath.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        return Files.newOutputStream(
                targetPath,
                StandardOpenOption.CREATE,
                StandardOpenOption.TRUNCATE_EXISTING,
                StandardOpenOption.WRITE);
    }

    /**
     * Opens an existing stored export file for reading.
     *
     * @throws IllegalArgumentException if {@code filePath} does not exist
     * @throws IOException if opening the underlying file stream fails
     */
    public InputStream openInputStream(String filePath) throws IOException {
        Path path = Paths.get(filePath);
        if (!Files.exists(path)) {
            throw new IllegalArgumentException("Export file does not exist: " + filePath);
        }
        return Files.newInputStream(path, StandardOpenOption.READ);
    }

    /** Gets the byte size of a stored file. */
    public long getFileSize(String filePath) throws IOException {
        Path path = Paths.get(filePath);
        return Files.size(path);
    }

    /** Deletes an export file if present. */
    public boolean deleteIfExists(String filePath) {
        if (filePath == null || filePath.isBlank()) {
            return false;
        }
        try {
            return Files.deleteIfExists(Paths.get(filePath));
        } catch (IOException ex) {
            return false;
        }
    }
}
