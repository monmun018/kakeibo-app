import React from "react";
import { describe, it, expect, vi, beforeEach } from "vitest";
import { render, screen, fireEvent, waitFor, within } from "@testing-library/react";
import { BackupScreen } from "../../../features/backup/BackupScreen";
import * as api from "../../../features/backup/api";
import { I18nProvider } from "../../../components/i18n-provider";
import { BffRequestError } from "../../../lib/bff-request";

const notificationMock = {
  success: vi.fn(),
  error: vi.fn(),
  info: vi.fn(),
};

vi.mock("../../../components/notification-provider", () => ({
  useNotification: () => notificationMock,
}));

vi.mock("../../../features/backup/api", () => ({
  createBackupJob: vi.fn(),
  getBackupJob: vi.fn(),
  downloadBackupZip: vi.fn(),
  uploadRestoreArchive: vi.fn(),
  commitRestore: vi.fn(),
  listRestoreHistory: vi.fn(),
}));

describe("BackupScreen", () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  const renderComponent = () => render(<I18nProvider><BackupScreen /></I18nProvider>);

  it("cancels a backup challenge without creating the backup", async () => {
    vi.mocked(api.createBackupJob).mockRejectedValueOnce(new BffRequestError({
      status: 403,
      code: "REAUTH_REQUIRED",
      details: { action: "CREATE_BACKUP_EXPORT", target: "backup:export", allowedMethods: ["PASSWORD"] },
    }));

    renderComponent();

    const start = screen.getByRole("button", { name: "Tạo bản sao lưu mới" });
    fireEvent.click(start);
    const dialog = await screen.findByRole("dialog", { name: "Confirm your identity" });
    fireEvent.click(within(dialog).getByRole("button", { name: "Cancel" }));

    await waitFor(() => expect(start).toBeEnabled());
    expect(api.createBackupJob).toHaveBeenCalledTimes(1);
    expect(notificationMock.error).not.toHaveBeenCalled();
  });

  it("renders backup tab by default with start backup button", () => {
    renderComponent();

    expect(screen.getByText("Sao lưu & Phục hồi dữ liệu (Full Backup / Restore)")).toBeInTheDocument();
    expect(screen.getByText("Tạo bản sao lưu mới")).toBeInTheDocument();
  });

  it("handles creating a backup job and showing completion status", async () => {
    vi.mocked(api.createBackupJob).mockResolvedValueOnce({
      jobId: "job-123",
      exportType: "BACKUP",
      format: "JSON_ZIP",
      status: "COMPLETED",
      rowCount: 42,
      fileSizeBytes: 2048,
      expiresAt: "2026-08-20T00:00:00Z",
      createdAt: "2026-08-19T00:00:00Z",
    });

    renderComponent();

    const startBtn = screen.getByText("Tạo bản sao lưu mới");
    fireEvent.click(startBtn);

    await waitFor(() => {
      expect(api.createBackupJob).toHaveBeenCalled();
      expect(screen.getByText("Tải xuống file .ZIP")).toBeInTheDocument();
    });
  });

  it("switches to restore tab and handles zip upload preview", async () => {
    vi.mocked(api.uploadRestoreArchive).mockResolvedValueOnce({
      sessionId: "session-456",
      schemaVersion: "1.0",
      appVersion: "2026.08",
      exportedAt: "2026-08-19T10:00:00Z",
      accountCount: 3,
      categoryCount: 8,
      transactionCount: 150,
      budgetCount: 4,
      checksumSha256: "abcdef1234567890",
    });

    renderComponent();

    // Switch tab
    const restoreTab = screen.getByText("Phục hồi dữ liệu (Restore)");
    fireEvent.click(restoreTab);

    expect(screen.getByText("Phục hồi dữ liệu từ file sao lưu (ZIP)")).toBeInTheDocument();

    const fileInput = document.querySelector("#restore-upload") as HTMLInputElement;
    const testFile = new File(["dummy_zip_bytes"], "backup.zip", {
      type: "application/zip",
    });

    fireEvent.change(fileInput, { target: { files: [testFile] } });

    await waitFor(() => {
      expect(api.uploadRestoreArchive).toHaveBeenCalledWith(testFile);
      expect(screen.getByText("Thông tin bản sao lưu (Manifest Inspection)")).toBeInTheDocument();
      expect(screen.getByText("150")).toBeInTheDocument(); // Transaction count
    });
  });

  it("switches to history tab and renders past restore sessions", async () => {
    vi.mocked(api.listRestoreHistory).mockResolvedValueOnce([
      {
        id: "session-999",
        strategy: "CLEAN_RESTORE",
        status: "COMMITTED",
        manifestJson: "{}",
        createdAt: "2026-08-19T10:00:00Z",
        completedAt: "2026-08-19T10:01:00Z",
      },
    ]);

    renderComponent();

    const historyTab = screen.getByText("Lịch sử phục hồi");
    fireEvent.click(historyTab);

    await waitFor(() => {
      expect(api.listRestoreHistory).toHaveBeenCalled();
      expect(screen.getByText("CLEAN_RESTORE")).toBeInTheDocument();
      expect(screen.getByText("COMMITTED")).toBeInTheDocument();
    });
  });

  it("renders error alert and retry button when history fetch fails", async () => {
    vi.mocked(api.listRestoreHistory).mockRejectedValueOnce(new Error("Lỗi kết nối máy chủ"));

    renderComponent();

    const historyTab = screen.getByText("Lịch sử phục hồi");
    fireEvent.click(historyTab);

    await waitFor(() => {
      expect(screen.getByText("Lỗi kết nối máy chủ")).toBeInTheDocument();
      expect(screen.getByText("Thử lại")).toBeInTheDocument();
    });

    // Test retry
    vi.mocked(api.listRestoreHistory).mockResolvedValueOnce([]);
    fireEvent.click(screen.getByText("Thử lại"));

    await waitFor(() => {
      expect(screen.getByText("Chưa có phiên phục hồi nào được ghi nhận.")).toBeInTheDocument();
    });
  });
});
