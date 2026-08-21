"use client";

import React, { useEffect, useRef, useState } from "react";
import { useNotification } from "../../components/notification-provider";
import {
  createBackupJob,
  getBackupJob,
  downloadBackupZip,
  uploadRestoreArchive,
  commitRestore,
  listRestoreHistory,
} from "./api";
import type {
  BackupJobDto,
  RestoreCommitResponse,
  RestorePreviewResponse,
  RestoreSessionDto,
  RestoreStrategy,
} from "./model";

export function BackupScreen() {
  const notification = useNotification();
  const [activeTab, setActiveTab] = useState<"backup" | "restore" | "history">("backup");

  // ─── Backup State ───
  const [isStartingBackup, setIsStartingBackup] = useState(false);
  const [currentBackupJob, setCurrentBackupJob] = useState<BackupJobDto | null>(null);
  const [isDownloading, setIsDownloading] = useState(false);
  const pollIntervalRef = useRef<NodeJS.Timeout | null>(null);

  // ─── Restore State ───
  const [isUploading, setIsUploading] = useState(false);
  const [restorePreview, setRestorePreview] = useState<RestorePreviewResponse | null>(null);
  const [selectedStrategy, setSelectedStrategy] = useState<RestoreStrategy>("MERGE");
  const [cleanConfirmText, setCleanConfirmText] = useState("");
  const [isCommitting, setIsCommitting] = useState(false);
  const [commitResult, setCommitResult] = useState<RestoreCommitResponse | null>(null);
  const [restoreError, setRestoreError] = useState<string | null>(null);

  // ─── History State ───
  const [historyList, setHistoryList] = useState<RestoreSessionDto[]>([]);
  const [isLoadingHistory, setIsLoadingHistory] = useState(false);
  const [historyError, setHistoryError] = useState<string | null>(null);

  // Polling for backup job progress
  useEffect(() => {
    if (
      !currentBackupJob ||
      currentBackupJob.status === "COMPLETED" ||
      currentBackupJob.status === "FAILED"
    ) {
      if (pollIntervalRef.current) {
        clearInterval(pollIntervalRef.current);
        pollIntervalRef.current = null;
      }
      return;
    }

    pollIntervalRef.current = setInterval(async () => {
      try {
        const updated = await getBackupJob(currentBackupJob.jobId);
        setCurrentBackupJob(updated);
        if (updated.status === "COMPLETED") {
          notification.success(`Đã đóng gói ${updated.rowCount ?? 0} bản ghi dữ liệu vào file ZIP.`);
        } else if (updated.status === "FAILED") {
          notification.error(updated.errorMessage || "Không thể tạo bản sao lưu");
        }
      } catch (err) {
        console.error("Failed to poll backup job", err);
      }
    }, 2000);

    return () => {
      if (pollIntervalRef.current) {
        clearInterval(pollIntervalRef.current);
      }
    };
  }, [currentBackupJob, notification]);

  // Load history when tab is clicked
  useEffect(() => {
    if (activeTab === "history") {
      fetchHistory();
    }
  }, [activeTab]);

  const fetchHistory = async () => {
    setIsLoadingHistory(true);
    setHistoryError(null);
    try {
      const data = await listRestoreHistory(15);
      setHistoryList(data);
    } catch (err: unknown) {
      console.error("Failed to load restore history", err);
      const message = err instanceof Error ? err.message : "Không thể tải lịch sử phục hồi";
      setHistoryError(message);
    } finally {
      setIsLoadingHistory(false);
    }
  };

  const handleStartBackup = async () => {
    setIsStartingBackup(true);
    try {
      const job = await createBackupJob();
      setCurrentBackupJob(job);
      notification.info("Hệ thống đang chuẩn bị gói dữ liệu ZIP...");
    } catch (err: unknown) {
      const message = err instanceof Error ? err.message : "Lỗi không xác định";
      notification.error(message);
    } finally {
      setIsStartingBackup(false);
    }
  };

  const handleDownloadBackup = async () => {
    if (!currentBackupJob) return;
    setIsDownloading(true);
    try {
      const blob = await downloadBackupZip(currentBackupJob.jobId);
      const url = window.URL.createObjectURL(blob);
      const a = document.createElement("a");
      a.href = url;
      a.download = `kakeibo-backup-${new Date().toISOString().slice(0, 10)}.zip`;
      document.body.appendChild(a);
      a.click();
      document.body.removeChild(a);
      window.URL.revokeObjectURL(url);
    } catch (err: unknown) {
      const message = err instanceof Error ? err.message : "Lỗi khi tải file";
      notification.error(message);
    } finally {
      setIsDownloading(false);
    }
  };

  const handleFileUpload = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;

    setIsUploading(true);
    setRestoreError(null);
    setRestorePreview(null);
    setCommitResult(null);
    setCleanConfirmText("");

    try {
      const preview = await uploadRestoreArchive(file);
      setRestorePreview(preview);
      notification.success(
        `Bản sao lưu chứa ${preview.accountCount} tài khoản, ${preview.categoryCount} danh mục, ${preview.transactionCount} giao dịch.`,
      );
    } catch (err: unknown) {
      const message = err instanceof Error ? err.message : "Không thể đọc file ZIP sao lưu";
      setRestoreError(message);
      notification.error(message);
    } finally {
      setIsUploading(false);
      e.target.value = "";
    }
  };

  const handleCommitRestore = async () => {
    if (!restorePreview) return;
    if (selectedStrategy === "CLEAN_RESTORE" && cleanConfirmText.trim().toUpperCase() !== "XAC NHAN") {
      setRestoreError('Vui lòng gõ đúng "XAC NHAN" để tiến hành khôi phục sạch.');
      return;
    }

    setIsCommitting(true);
    setRestoreError(null);

    try {
      const result = await commitRestore(restorePreview.sessionId, selectedStrategy);
      setCommitResult(result);
      notification.success(
        `Đã phục hồi ${result.transactionsRestored} giao dịch, ${result.accountsRestored} tài khoản.`,
      );
    } catch (err: unknown) {
      const message = err instanceof Error ? err.message : "Lỗi khi phục hồi dữ liệu";
      setRestoreError(message);
      notification.error(message);
    } finally {
      setIsCommitting(false);
    }
  };

  return (
    <div className="space-y-6">
      {/* Header */}
      <div>
        <h1 className="text-2xl font-bold text-gray-900 dark:text-white">
          Sao lưu & Phục hồi dữ liệu (Full Backup / Restore)
        </h1>
        <p className="text-sm text-gray-500 dark:text-gray-400 mt-1">
          Đóng gói toàn bộ tài khoản, danh mục, giao dịch và ngân sách thành file JSON ZIP chuẩn, hoặc khôi
          phục dữ liệu từ bản sao lưu trước đó.
        </p>
      </div>

      {/* Tabs */}
      <div className="flex border-b border-gray-200 dark:border-gray-700 space-x-6">
        <button
          type="button"
          onClick={() => setActiveTab("backup")}
          className={`pb-3 text-sm font-medium transition-colors border-b-2 ${
            activeTab === "backup"
              ? "border-indigo-600 text-indigo-600 dark:border-indigo-400 dark:text-indigo-400"
              : "border-transparent text-gray-500 hover:text-gray-700 dark:text-gray-400 dark:hover:text-gray-200"
          }`}
        >
          Tạo bản sao lưu (Backup)
        </button>
        <button
          type="button"
          onClick={() => setActiveTab("restore")}
          className={`pb-3 text-sm font-medium transition-colors border-b-2 ${
            activeTab === "restore"
              ? "border-indigo-600 text-indigo-600 dark:border-indigo-400 dark:text-indigo-400"
              : "border-transparent text-gray-500 hover:text-gray-700 dark:text-gray-400 dark:hover:text-gray-200"
          }`}
        >
          Phục hồi dữ liệu (Restore)
        </button>
        <button
          type="button"
          onClick={() => setActiveTab("history")}
          className={`pb-3 text-sm font-medium transition-colors border-b-2 ${
            activeTab === "history"
              ? "border-indigo-600 text-indigo-600 dark:border-indigo-400 dark:text-indigo-400"
              : "border-transparent text-gray-500 hover:text-gray-700 dark:text-gray-400 dark:hover:text-gray-200"
          }`}
        >
          Lịch sử phục hồi
        </button>
      </div>

      {/* Tab 1: Backup */}
      {activeTab === "backup" && (
        <div className="bg-white dark:bg-gray-800 rounded-xl shadow-sm border border-gray-100 dark:border-gray-700 p-6 space-y-6">
          <div className="flex items-start justify-between">
            <div>
              <h2 className="text-lg font-semibold text-gray-900 dark:text-white">
                Bản sao lưu toàn bộ (Full Backup ZIP)
              </h2>
              <p className="text-sm text-gray-500 dark:text-gray-400 mt-1">
                Gói sao lưu chứa toàn bộ dữ liệu tài chính cốt lõi:
              </p>
            </div>
            <button
              type="button"
              onClick={handleStartBackup}
              disabled={
                isStartingBackup ||
                currentBackupJob?.status === "PROCESSING" ||
                currentBackupJob?.status === "QUEUED"
              }
              className="inline-flex items-center px-4 py-2 bg-indigo-600 hover:bg-indigo-700 text-white text-sm font-medium rounded-lg shadow-sm disabled:opacity-50 transition-colors"
            >
              {isStartingBackup ? "Đang khởi tạo..." : "Tạo bản sao lưu mới"}
            </button>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
            <div className="p-4 bg-gray-50 dark:bg-gray-700/50 rounded-lg border border-gray-200/60 dark:border-gray-600/60">
              <div className="text-xs font-semibold uppercase tracking-wider text-gray-500 dark:text-gray-400">
                Tài khoản (accounts.json)
              </div>
              <div className="text-sm text-gray-800 dark:text-gray-200 mt-1">
                Ví tiền, thẻ tín dụng, tài khoản ngân hàng và số dư ban đầu.
              </div>
            </div>
            <div className="p-4 bg-gray-50 dark:bg-gray-700/50 rounded-lg border border-gray-200/60 dark:border-gray-600/60">
              <div className="text-xs font-semibold uppercase tracking-wider text-gray-500 dark:text-gray-400">
                Danh mục (categories.json)
              </div>
              <div className="text-sm text-gray-800 dark:text-gray-200 mt-1">
                Toàn bộ danh mục thu/chi, biểu tượng và màu sắc.
              </div>
            </div>
            <div className="p-4 bg-gray-50 dark:bg-gray-700/50 rounded-lg border border-gray-200/60 dark:border-gray-600/60">
              <div className="text-xs font-semibold uppercase tracking-wider text-gray-500 dark:text-gray-400">
                Giao dịch (transactions.json)
              </div>
              <div className="text-sm text-gray-800 dark:text-gray-200 mt-1">
                Toàn bộ lịch sử thu/chi, chuyển khoản và ghi chú.
              </div>
            </div>
            <div className="p-4 bg-gray-50 dark:bg-gray-700/50 rounded-lg border border-gray-200/60 dark:border-gray-600/60">
              <div className="text-xs font-semibold uppercase tracking-wider text-gray-500 dark:text-gray-400">
                Ngân sách (budgets.json)
              </div>
              <div className="text-sm text-gray-800 dark:text-gray-200 mt-1">
                Kế hoạch ngân sách tháng theo từng danh mục.
              </div>
            </div>
          </div>

          {/* Progress / Status Card */}
          {currentBackupJob && (
            <div className="mt-6 p-5 rounded-lg border border-indigo-100 bg-indigo-50/50 dark:bg-indigo-950/30 dark:border-indigo-900 space-y-4">
              <div className="flex items-center justify-between">
                <div className="flex items-center space-x-3">
                  <span
                    className={`inline-block w-3 h-3 rounded-full ${
                      currentBackupJob.status === "COMPLETED"
                        ? "bg-emerald-500"
                        : currentBackupJob.status === "FAILED"
                          ? "bg-red-500"
                          : "bg-amber-500 animate-ping"
                    }`}
                  />
                  <div>
                    <div className="text-sm font-semibold text-gray-900 dark:text-white">
                      Trạng thái sao lưu:{" "}
                      <span className="uppercase text-xs font-bold text-indigo-600 dark:text-indigo-400">
                        {currentBackupJob.status}
                      </span>
                    </div>
                    <div className="text-xs text-gray-500 dark:text-gray-400">
                      Mã phiên: {currentBackupJob.jobId}
                    </div>
                  </div>
                </div>

                {currentBackupJob.status === "COMPLETED" && (
                  <button
                    type="button"
                    onClick={handleDownloadBackup}
                    disabled={isDownloading}
                    className="inline-flex items-center px-4 py-2 bg-emerald-600 hover:bg-emerald-700 text-white text-sm font-medium rounded-lg shadow-sm transition-colors"
                  >
                    {isDownloading ? "Đang tải xuống..." : "Tải xuống file .ZIP"}
                  </button>
                )}
              </div>

              {currentBackupJob.status === "COMPLETED" && (
                <div className="text-xs text-gray-600 dark:text-gray-300 pt-2 border-t border-indigo-100/60 dark:border-indigo-900/60 flex items-center justify-between">
                  <span>Tổng số thực thể: {currentBackupJob.rowCount ?? 0}</span>
                  <span>Kích thước: {((currentBackupJob.fileSizeBytes ?? 0) / 1024).toFixed(1)} KB</span>
                  <span>Hết hạn tải: {new Date(currentBackupJob.expiresAt).toLocaleDateString()}</span>
                </div>
              )}
            </div>
          )}
        </div>
      )}

      {/* Tab 2: Restore */}
      {activeTab === "restore" && (
        <div className="bg-white dark:bg-gray-800 rounded-xl shadow-sm border border-gray-100 dark:border-gray-700 p-6 space-y-6">
          <div>
            <h2 className="text-lg font-semibold text-gray-900 dark:text-white">
              Phục hồi dữ liệu từ file sao lưu (ZIP)
            </h2>
            <p className="text-sm text-gray-500 dark:text-gray-400 mt-1">
              Chọn file `.zip` đã được sao lưu từ Kakeibo để kiểm tra và khôi phục vào hệ thống.
            </p>
          </div>

          {/* Upload Dropzone */}
          <div className="border-2 border-dashed border-gray-300 dark:border-gray-600 rounded-xl p-8 text-center hover:border-indigo-500 transition-colors">
            <input
              type="file"
              id="restore-upload"
              accept=".zip"
              onChange={handleFileUpload}
              className="hidden"
              disabled={isUploading || isCommitting}
            />
            <label htmlFor="restore-upload" className="cursor-pointer space-y-2 block">
              <svg
                className="mx-auto h-12 w-12 text-gray-400"
                stroke="currentColor"
                fill="none"
                viewBox="0 0 48 48"
                aria-hidden="true"
              >
                <path
                  d="M28 8H12a4 4 0 00-4 4v20m32-12v8m0 0v8a4 4 0 01-4 4H12a4 4 0 01-4-4v-4m32-4l-3.172-3.172a4 4 0 00-5.656 0L28 28M8 32l9.172-9.172a4 4 0 015.656 0L28 28m0 0l4 4m4-24h8m-4-4v8m-12 4h.02"
                  strokeWidth="2"
                  strokeLinecap="round"
                  strokeLinejoin="round"
                />
              </svg>
              <div className="text-sm font-medium text-indigo-600 dark:text-indigo-400">
                {isUploading ? "Đang kiểm tra file..." : "Nhấp để chọn file .ZIP sao lưu"}
              </div>
              <p className="text-xs text-gray-500 dark:text-gray-400">
                Chỉ chấp nhận định dạng file ZIP hợp lệ
              </p>
            </label>
          </div>

          {restoreError && (
            <div className="p-4 bg-red-50 dark:bg-red-950/40 border border-red-200 dark:border-red-800 rounded-lg text-sm text-red-700 dark:text-red-300">
              {restoreError}
            </div>
          )}

          {/* Manifest Preview */}
          {restorePreview && !commitResult && (
            <div className="space-y-6 pt-4 border-t border-gray-100 dark:border-gray-700">
              <div>
                <h3 className="text-md font-semibold text-gray-900 dark:text-white">
                  Thông tin bản sao lưu (Manifest Inspection)
                </h3>
                <div className="grid grid-cols-2 sm:grid-cols-4 gap-4 mt-3">
                  <div className="p-3 bg-gray-50 dark:bg-gray-700/50 rounded-lg">
                    <span className="text-xs text-gray-500 dark:text-gray-400">Tài khoản</span>
                    <div className="text-lg font-bold text-gray-900 dark:text-white">
                      {restorePreview.accountCount}
                    </div>
                  </div>
                  <div className="p-3 bg-gray-50 dark:bg-gray-700/50 rounded-lg">
                    <span className="text-xs text-gray-500 dark:text-gray-400">Danh mục</span>
                    <div className="text-lg font-bold text-gray-900 dark:text-white">
                      {restorePreview.categoryCount}
                    </div>
                  </div>
                  <div className="p-3 bg-gray-50 dark:bg-gray-700/50 rounded-lg">
                    <span className="text-xs text-gray-500 dark:text-gray-400">Giao dịch</span>
                    <div className="text-lg font-bold text-gray-900 dark:text-white">
                      {restorePreview.transactionCount}
                    </div>
                  </div>
                  <div className="p-3 bg-gray-50 dark:bg-gray-700/50 rounded-lg">
                    <span className="text-xs text-gray-500 dark:text-gray-400">Ngân sách</span>
                    <div className="text-lg font-bold text-gray-900 dark:text-white">
                      {restorePreview.budgetCount}
                    </div>
                  </div>
                </div>
                <div className="text-xs text-gray-500 dark:text-gray-400 mt-2">
                  Ngày xuất bản: {new Date(restorePreview.exportedAt).toLocaleString()} | SHA-256:{" "}
                  <code className="text-xs bg-gray-100 dark:bg-gray-700 px-1 py-0.5 rounded">
                    {restorePreview.checksumSha256.slice(0, 16)}...
                  </code>
                </div>
              </div>

              {/* Strategy selection */}
              <div className="space-y-4">
                <h3 className="text-md font-semibold text-gray-900 dark:text-white">
                  Chọn chiến lược phục hồi
                </h3>
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                  <label
                    className={`p-4 rounded-xl border-2 cursor-pointer transition-all ${
                      selectedStrategy === "MERGE"
                        ? "border-indigo-600 bg-indigo-50/40 dark:bg-indigo-950/20 dark:border-indigo-500"
                        : "border-gray-200 dark:border-gray-700 hover:border-gray-300"
                    }`}
                  >
                    <div className="flex items-center space-x-3">
                      <input
                        type="radio"
                        name="strategy"
                        value="MERGE"
                        checked={selectedStrategy === "MERGE"}
                        onChange={() => setSelectedStrategy("MERGE")}
                        className="text-indigo-600 focus:ring-indigo-500"
                      />
                      <div>
                        <div className="text-sm font-semibold text-gray-900 dark:text-white">
                          Hợp nhất dữ liệu (Merge)
                        </div>
                        <div className="text-xs text-gray-500 dark:text-gray-400 mt-0.5">
                          Giữ lại dữ liệu hiện có, gộp tài khoản/danh mục theo tên và bổ sung các giao dịch
                          mới.
                        </div>
                      </div>
                    </div>
                  </label>

                  <label
                    className={`p-4 rounded-xl border-2 cursor-pointer transition-all ${
                      selectedStrategy === "CLEAN_RESTORE"
                        ? "border-red-500 bg-red-50/40 dark:bg-red-950/20 dark:border-red-500"
                        : "border-gray-200 dark:border-gray-700 hover:border-gray-300"
                    }`}
                  >
                    <div className="flex items-center space-x-3">
                      <input
                        type="radio"
                        name="strategy"
                        value="CLEAN_RESTORE"
                        checked={selectedStrategy === "CLEAN_RESTORE"}
                        onChange={() => setSelectedStrategy("CLEAN_RESTORE")}
                        className="text-red-600 focus:ring-red-500"
                      />
                      <div>
                        <div className="text-sm font-semibold text-gray-900 dark:text-white">
                          Khôi phục sạch (Clean Restore)
                        </div>
                        <div className="text-xs text-red-500 dark:text-red-400 mt-0.5">
                          Xóa toàn bộ dữ liệu hiện tại và nạp y nguyên snapshot từ bản sao lưu.
                        </div>
                      </div>
                    </div>
                  </label>
                </div>

                {selectedStrategy === "CLEAN_RESTORE" && (
                  <div className="p-4 bg-red-50 dark:bg-red-950/50 border border-red-200 dark:border-red-900 rounded-lg space-y-3">
                    <div className="text-sm font-semibold text-red-800 dark:text-red-200">
                      ⚠️ Cảnh báo: Hành động này không thể hoàn tác!
                    </div>
                    <p className="text-xs text-red-700 dark:text-red-300">
                      Toàn bộ tài khoản, giao dịch và danh mục hiện tại của bạn sẽ bị xóa sạch hoàn toàn trước
                      khi nạp dữ liệu từ bản sao lưu.
                    </p>
                    <div>
                      <label className="block text-xs font-medium text-red-800 dark:text-red-200 mb-1">
                        Gõ chữ <strong className="uppercase">XAC NHAN</strong> để đồng ý:
                      </label>
                      <input
                        type="text"
                        value={cleanConfirmText}
                        onChange={(e) => setCleanConfirmText(e.target.value)}
                        placeholder="XAC NHAN"
                        className="px-3 py-1.5 text-sm border border-red-300 dark:border-red-700 rounded-lg focus:ring-red-500 focus:border-red-500 dark:bg-gray-800 text-gray-900 dark:text-white"
                      />
                    </div>
                  </div>
                )}
              </div>

              {/* Commit Button */}
              <div className="flex justify-end space-x-4 pt-4 border-t border-gray-100 dark:border-gray-700">
                <button
                  type="button"
                  onClick={() => setRestorePreview(null)}
                  disabled={isCommitting}
                  className="px-4 py-2 border border-gray-300 dark:border-gray-600 rounded-lg text-sm text-gray-700 dark:text-gray-300 hover:bg-gray-50 dark:hover:bg-gray-700 transition-colors"
                >
                  Hủy bỏ
                </button>
                <button
                  type="button"
                  onClick={handleCommitRestore}
                  disabled={
                    isCommitting ||
                    (selectedStrategy === "CLEAN_RESTORE" &&
                      cleanConfirmText.trim().toUpperCase() !== "XAC NHAN")
                  }
                  className={`px-5 py-2 rounded-lg text-sm font-semibold text-white shadow-sm transition-colors ${
                    selectedStrategy === "CLEAN_RESTORE"
                      ? "bg-red-600 hover:bg-red-700 disabled:opacity-50"
                      : "bg-indigo-600 hover:bg-indigo-700 disabled:opacity-50"
                  }`}
                >
                  {isCommitting ? "Đang phục hồi dữ liệu..." : "Tiến hành khôi phục"}
                </button>
              </div>
            </div>
          )}

          {/* Commit Summary */}
          {commitResult && (
            <div className="p-6 bg-emerald-50 dark:bg-emerald-950/40 border border-emerald-200 dark:border-emerald-800 rounded-xl space-y-4">
              <div className="flex items-center space-x-3">
                <div className="w-8 h-8 rounded-full bg-emerald-500 text-white flex items-center justify-center font-bold">
                  ✓
                </div>
                <div>
                  <h3 className="text-md font-semibold text-emerald-900 dark:text-emerald-100">
                    Khôi phục dữ liệu thành công!
                  </h3>
                  <p className="text-xs text-emerald-700 dark:text-emerald-300">
                    Dữ liệu đã được nạp và đồng bộ vào hệ thống.
                  </p>
                </div>
              </div>

              <div className="grid grid-cols-2 sm:grid-cols-4 gap-3 pt-3 border-t border-emerald-200 dark:border-emerald-800">
                <div className="text-xs text-emerald-800 dark:text-emerald-200">
                  Tài khoản: <strong>{commitResult.accountsRestored}</strong>
                </div>
                <div className="text-xs text-emerald-800 dark:text-emerald-200">
                  Danh mục: <strong>{commitResult.categoriesRestored}</strong>
                </div>
                <div className="text-xs text-emerald-800 dark:text-emerald-200">
                  Giao dịch: <strong>{commitResult.transactionsRestored}</strong>
                </div>
                <div className="text-xs text-emerald-800 dark:text-emerald-200">
                  Ngân sách: <strong>{commitResult.budgetsRestored}</strong>
                </div>
              </div>

              <div className="pt-2 flex justify-end">
                <button
                  type="button"
                  onClick={() => {
                    setCommitResult(null);
                    setRestorePreview(null);
                  }}
                  className="px-4 py-1.5 bg-emerald-600 hover:bg-emerald-700 text-white text-xs font-medium rounded-lg shadow-sm"
                >
                  Xong
                </button>
              </div>
            </div>
          )}
        </div>
      )}

      {/* Tab 3: History */}
      {activeTab === "history" && (
        <div className="bg-white dark:bg-gray-800 rounded-xl shadow-sm border border-gray-100 dark:border-gray-700 p-6 space-y-4">
          <div className="flex items-center justify-between">
            <h2 className="text-lg font-semibold text-gray-900 dark:text-white">
              Lịch sử các phiên phục hồi
            </h2>
            <button
              type="button"
              onClick={fetchHistory}
              disabled={isLoadingHistory}
              className="text-xs text-indigo-600 dark:text-indigo-400 hover:underline disabled:opacity-50"
            >
              {isLoadingHistory ? "Đang tải..." : "Làm mới"}
            </button>
          </div>

          {historyError && (
            <div className="p-4 bg-red-50 dark:bg-red-950/40 border border-red-200 dark:border-red-800 rounded-lg flex items-center justify-between">
              <span className="text-sm text-red-700 dark:text-red-300">{historyError}</span>
              <button
                type="button"
                onClick={fetchHistory}
                disabled={isLoadingHistory}
                className="text-xs font-semibold text-red-700 dark:text-red-300 hover:underline ml-4"
              >
                Thử lại
              </button>
            </div>
          )}

          {!historyError && historyList.length === 0 ? (
            <div className="text-center py-10 text-sm text-gray-500 dark:text-gray-400">
              Chưa có phiên phục hồi nào được ghi nhận.
            </div>
          ) : !historyError ? (
            <div className="overflow-x-auto">
              <table className="w-full text-left text-sm text-gray-700 dark:text-gray-300">
                <thead className="bg-gray-50 dark:bg-gray-700/50 text-xs font-medium uppercase text-gray-500 dark:text-gray-400 border-b border-gray-200 dark:border-gray-700">
                  <tr>
                    <th className="py-3 px-4">Thời gian</th>
                    <th className="py-3 px-4">Chiến lược</th>
                    <th className="py-3 px-4">Trạng thái</th>
                    <th className="py-3 px-4">Hoàn thành</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-gray-100 dark:divide-gray-700">
                  {historyList.map((item) => (
                    <tr key={item.id}>
                      <td className="py-3 px-4 text-xs font-mono">
                        {new Date(item.createdAt).toLocaleString()}
                      </td>
                      <td className="py-3 px-4">
                        <span
                          className={`text-xs px-2 py-0.5 rounded font-medium ${
                            item.strategy === "CLEAN_RESTORE"
                              ? "bg-red-100 text-red-700 dark:bg-red-950/60 dark:text-red-300"
                              : "bg-indigo-100 text-indigo-700 dark:bg-indigo-950/60 dark:text-indigo-300"
                          }`}
                        >
                          {item.strategy ?? "N/A"}
                        </span>
                      </td>
                      <td className="py-3 px-4">
                        <span
                          className={`text-xs px-2 py-0.5 rounded font-medium ${
                            item.status === "COMMITTED"
                              ? "bg-emerald-100 text-emerald-700 dark:bg-emerald-950/60 dark:text-emerald-300"
                              : item.status === "FAILED"
                                ? "bg-red-100 text-red-700 dark:bg-red-950/60 dark:text-red-300"
                                : "bg-gray-100 text-gray-700 dark:bg-gray-700 dark:text-gray-300"
                          }`}
                        >
                          {item.status}
                        </span>
                      </td>
                      <td className="py-3 px-4 text-xs text-gray-500">
                        {item.completedAt ? new Date(item.completedAt).toLocaleString() : "—"}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          ) : null}
        </div>
      )}
    </div>
  );
}
