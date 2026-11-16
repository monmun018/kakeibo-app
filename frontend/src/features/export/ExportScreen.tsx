"use client";

import React, { useCallback, useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { Download, FileSpreadsheet, FileText, History, Loader2, RefreshCw } from "lucide-react";
import { useNotification } from "../../components/notification-provider";
import { useSafeQueryClient } from "../../lib/query-client";
import { listAccounts } from "../accounts";
import { listCategories } from "../categories";
import { ReauthCancelledError, useActionReauth } from "../reauth";
import { createTransactionExport, downloadExportArtifact, getExportJob, listExportJobs } from "./api";
import type { ExportFormat, ExportJob, ExportScope } from "./model";

function computePresetRange(preset: "this-month" | "last-month" | "last-3-months" | "all" | "custom"): {
  from: string;
  to: string;
} {
  const now = new Date();
  if (preset === "this-month") {
    const year = now.getFullYear();
    const month = String(now.getMonth() + 1).padStart(2, "0");
    const lastDay = new Date(year, now.getMonth() + 1, 0).getDate();
    return {
      from: `${year}-${month}-01`,
      to: `${year}-${month}-${String(lastDay).padStart(2, "0")}`,
    };
  }
  if (preset === "last-month") {
    const prevDate = new Date(now.getFullYear(), now.getMonth() - 1, 1);
    const year = prevDate.getFullYear();
    const month = String(prevDate.getMonth() + 1).padStart(2, "0");
    const lastDay = new Date(year, prevDate.getMonth() + 1, 0).getDate();
    return {
      from: `${year}-${month}-01`,
      to: `${year}-${month}-${String(lastDay).padStart(2, "0")}`,
    };
  }
  if (preset === "last-3-months") {
    const threeMonthsAgo = new Date(now.getFullYear(), now.getMonth() - 2, 1);
    const fromMonth = String(threeMonthsAgo.getMonth() + 1).padStart(2, "0");
    const currentMonth = String(now.getMonth() + 1).padStart(2, "0");
    const lastDay = new Date(now.getFullYear(), now.getMonth() + 1, 0).getDate();
    return {
      from: `${threeMonthsAgo.getFullYear()}-${fromMonth}-01`,
      to: `${now.getFullYear()}-${currentMonth}-${String(lastDay).padStart(2, "0")}`,
    };
  }
  return { from: "", to: "" };
}

export function ExportScreen() {
  const notification = useNotification();
  const queryClient = useSafeQueryClient();
  const { run, reauthDialog } = useActionReauth();

  // Filter form state
  const [datePreset, setDatePreset] = useState<
    "this-month" | "last-month" | "last-3-months" | "all" | "custom"
  >("this-month");
  const [from, setFrom] = useState<string>(() => computePresetRange("this-month").from);
  const [to, setTo] = useState<string>(() => computePresetRange("this-month").to);
  const [accountId, setAccountId] = useState<string>("");
  const [categoryId, setCategoryId] = useState<string>("");
  const [type, setType] = useState<string>("");
  const [format, setFormat] = useState<ExportFormat>("CSV");
  const [scope, setScope] = useState<ExportScope>("FILTERED");

  // Job execution state
  const [submitting, setSubmitting] = useState(false);
  const [activeJob, setActiveJob] = useState<ExportJob | null>(null);
  const [downloadingJobId, setDownloadingJobId] = useState<string | null>(null);

  // Initialize date range based on preset
  const applyPreset = useCallback(
    (preset: "this-month" | "last-month" | "last-3-months" | "all" | "custom") => {
      setDatePreset(preset);
      if (preset !== "custom") {
        const range = computePresetRange(preset);
        setFrom(range.from);
        setTo(range.to);
      }
    },
    [],
  );

  const { data: refsData, isLoading: loadingRefs } = useQuery(
    {
      queryKey: ["export", "references"],
      queryFn: async () => {
        try {
          const [accs, cats] = await Promise.all([listAccounts(), listCategories()]);
          return { accounts: accs, categories: cats };
        } catch (err) {
          notification.error("Không thể tải danh sách tài khoản hoặc danh mục");
          throw err;
        }
      },
      staleTime: 0,
    },
    queryClient,
  );
  const accounts = refsData?.accounts ?? [];
  const categories = refsData?.categories ?? [];

  const {
    data: history = [],
    isLoading: loadingHistory,
    refetch: refetchHistory,
  } = useQuery(
    {
      queryKey: ["export", "history"],
      queryFn: async () => {
        const res = await listExportJobs(15);
        return res.items;
      },
      staleTime: 0,
    },
    queryClient,
  );

  const loadHistory = useCallback(async () => {
    await refetchHistory();
  }, [refetchHistory]);

  const isJobRunning = Boolean(
    activeJob &&
      activeJob.status !== "COMPLETED" &&
      activeJob.status !== "FAILED" &&
      activeJob.status !== "EXPIRED",
  );

  useQuery(
    {
      queryKey: ["export", "active-job", activeJob?.jobId],
      queryFn: async () => {
        if (!activeJob) return null;
        const updated = await getExportJob(activeJob.jobId);
        setActiveJob(updated);
        if (updated.status === "COMPLETED") {
          notification.success(`Export hoàn tất: ${updated.rowCount ?? 0} giao dịch.`);
          void loadHistory();
        } else if (updated.status === "FAILED") {
          notification.error(`Export thất bại: ${updated.errorMessage ?? "Lỗi không xác định"}`);
          void loadHistory();
        }
        return updated;
      },
      enabled: isJobRunning,
      refetchInterval: isJobRunning ? 2000 : false,
    },
    queryClient,
  );

  const handleDownload = async (job: ExportJob) => {
    try {
      setDownloadingJobId(job.jobId);
      const blob = await run((grantId) => downloadExportArtifact(job.jobId, grantId));
      const ext = job.format === "XLSX" ? ".xlsx" : ".csv";
      const filename = `kakeibo_transactions_${job.jobId.slice(0, 8)}${ext}`;

      const url = window.URL.createObjectURL(blob);
      const link = document.createElement("a");
      link.href = url;
      link.download = filename;
      document.body.appendChild(link);
      link.click();
      document.body.removeChild(link);
      window.URL.revokeObjectURL(url);

      notification.success("Đã tải xuống file export thành công.");
    } catch (error) {
      if (!(error instanceof ReauthCancelledError)) notification.error("Không thể tải file export. Vui lòng thử lại.");
    } finally {
      setDownloadingJobId(null);
    }
  };

  const handleSubmitExport = async (e: React.FormEvent) => {
    e.preventDefault();
    try {
      setSubmitting(true);
      const input = {
        from: from || undefined,
        to: to || undefined,
        accountId: accountId || undefined,
        categoryId: categoryId || undefined,
        type: type || undefined,
        scope,
        format,
      };
      const job = await run((grantId) => createTransactionExport(input, grantId));

      setActiveJob(job);
      notification.info("Đã tạo yêu cầu xuất dữ liệu. Hệ thống đang tạo file...");
      loadHistory();
    } catch (error) {
      if (!(error instanceof ReauthCancelledError)) notification.error("Không thể tạo yêu cầu xuất dữ liệu. Vui lòng thử lại.");
    } finally {
      setSubmitting(false);
    }
  };

  const formatFileSize = (bytes?: number) => {
    if (!bytes || bytes === 0) return "0 B";
    if (bytes < 1024) return `${bytes} B`;
    if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
    return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
  };

  return (
    <div className="mx-auto max-w-5xl space-y-6 pb-12">
      {reauthDialog}
      {/* Page Header */}
      <div>
        <h1 className="text-2xl font-bold tracking-tight text-zinc-900">Export dữ liệu</h1>
        <p className="mt-1 text-sm text-zinc-500">
          Xuất dữ liệu giao dịch của bạn dưới dạng CSV hoặc Excel (XLSX) theo bộ lọc tùy chọn.
        </p>
      </div>

      {/* Active Job Progress Banner */}
      {activeJob && (
        <div
          className={`rounded-xl border p-5 ${
            activeJob.status === "COMPLETED"
              ? "border-emerald-200 bg-emerald-50/70 text-emerald-950"
              : activeJob.status === "FAILED"
                ? "border-rose-200 bg-rose-50/70 text-rose-950"
                : "border-sky-200 bg-sky-50/70 text-sky-950"
          }`}
        >
          <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
            <div className="flex items-center gap-3">
              {activeJob.status === "QUEUED" || activeJob.status === "PROCESSING" ? (
                <Loader2 className="h-6 w-6 animate-spin text-sky-600" />
              ) : activeJob.status === "COMPLETED" ? (
                <FileSpreadsheet className="h-6 w-6 text-emerald-600" />
              ) : (
                <FileText className="h-6 w-6 text-rose-600" />
              )}
              <div>
                <h2 className="text-sm font-semibold">
                  {activeJob.status === "QUEUED" && "Yêu cầu đã xếp hàng..."}
                  {activeJob.status === "PROCESSING" && "Đang xử lý xuất dữ liệu..."}
                  {activeJob.status === "COMPLETED" && "File đã sẵn sàng để tải xuống!"}
                  {activeJob.status === "FAILED" && "Quá trình xuất dữ liệu gặp lỗi"}
                </h2>
                <p className="mt-0.5 text-xs opacity-80">
                  {activeJob.status === "COMPLETED"
                    ? `Đã tạo file ${activeJob.format} với ${activeJob.rowCount ?? 0} giao dịch (${formatFileSize(activeJob.fileSizeBytes)})`
                    : activeJob.status === "FAILED"
                      ? (activeJob.errorMessage ?? "Lỗi xử lý file")
                      : "File đang được tạo ngầm trong hệ thống, bạn có thể tải xuống ngay khi hoàn thành."}
                </p>
              </div>
            </div>

            {activeJob.status === "COMPLETED" && (
              <button
                type="button"
                onClick={() => handleDownload(activeJob)}
                disabled={downloadingJobId === activeJob.jobId}
                className="inline-flex items-center justify-center gap-2 rounded-lg bg-emerald-600 px-4 py-2 text-sm font-medium text-white shadow-sm transition-colors hover:bg-emerald-700 disabled:opacity-50"
              >
                {downloadingJobId === activeJob.jobId ? (
                  <Loader2 className="h-4 w-4 animate-spin" />
                ) : (
                  <Download className="h-4 w-4" />
                )}
                Tải file về
              </button>
            )}
          </div>
        </div>
      )}

      {/* Main Export Configuration Card */}
      <div className="rounded-xl border border-zinc-200 bg-white p-6 shadow-sm">
        <h2 className="text-base font-semibold text-zinc-900">
          Cấu hình xuất dữ liệu giao dịch
        </h2>

        <form onSubmit={handleSubmitExport} className="mt-6 space-y-6">
          {/* Format Selector */}
          <div>
            <label className="block text-sm font-medium text-zinc-700">
              Định dạng file
            </label>
            <div className="mt-2 grid grid-cols-2 gap-3 sm:w-80">
              <button
                type="button"
                onClick={() => setFormat("CSV")}
                className={`flex items-center justify-center gap-2 rounded-lg border px-4 py-2.5 text-sm font-medium transition-colors ${
                  format === "CSV"
                    ? "border-emerald-600 bg-emerald-50 text-emerald-700"
                    : "border-zinc-200 bg-zinc-50/50 text-zinc-700 hover:bg-zinc-100"
                }`}
              >
                <FileText className="h-4 w-4" />
                CSV (.csv)
              </button>

              <button
                type="button"
                onClick={() => setFormat("XLSX")}
                className={`flex items-center justify-center gap-2 rounded-lg border px-4 py-2.5 text-sm font-medium transition-colors ${
                  format === "XLSX"
                    ? "border-emerald-600 bg-emerald-50 text-emerald-700"
                    : "border-zinc-200 bg-zinc-50/50 text-zinc-700 hover:bg-zinc-100"
                }`}
              >
                <FileSpreadsheet className="h-4 w-4" />
                Excel (.xlsx)
              </button>
            </div>
          </div>

          {/* Date Range & Presets */}
          <div>
            <label className="block text-sm font-medium text-zinc-700">
              Khoảng thời gian
            </label>
            <div className="mt-2 flex flex-wrap gap-2">
              {[
                { key: "this-month", label: "Tháng này" },
                { key: "last-month", label: "Tháng trước" },
                { key: "last-3-months", label: "3 tháng gần nhất" },
                { key: "all", label: "Tất cả thời gian" },
                { key: "custom", label: "Tùy chọn" },
              ].map((p) => (
                <button
                  key={p.key}
                  type="button"
                  onClick={() => applyPreset(p.key as typeof datePreset)}
                  className={`rounded-lg px-3 py-1.5 text-xs font-medium transition-colors ${
                    datePreset === p.key
                      ? "bg-zinc-900 text-white"
                      : "bg-zinc-100 text-zinc-600 hover:bg-zinc-200"
                  }`}
                >
                  {p.label}
                </button>
              ))}
            </div>

            <div className="mt-3 grid grid-cols-1 gap-3 sm:grid-cols-2">
              <div>
                <label className="block text-xs text-zinc-500">Từ ngày</label>
                <input
                  type="date"
                  value={from}
                  onChange={(e) => {
                    setFrom(e.target.value);
                    setDatePreset("custom");
                  }}
                  className="mt-1 block w-full rounded-lg border border-zinc-200 bg-white px-3 py-2 text-sm text-zinc-900 focus:border-emerald-600 focus:outline-none focus:ring-1 focus:ring-emerald-600"
                />
              </div>

              <div>
                <label className="block text-xs text-zinc-500">Đến ngày</label>
                <input
                  type="date"
                  value={to}
                  onChange={(e) => {
                    setTo(e.target.value);
                    setDatePreset("custom");
                  }}
                  className="mt-1 block w-full rounded-lg border border-zinc-200 bg-white px-3 py-2 text-sm text-zinc-900 focus:border-emerald-600 focus:outline-none focus:ring-1 focus:ring-emerald-600"
                />
              </div>
            </div>
          </div>

          {/* Filtering options: Account, Category, Type */}
          <div className="grid grid-cols-1 gap-4 sm:grid-cols-3">
            {/* Account filter */}
            <div>
              <label className="block text-sm font-medium text-zinc-700">Tài khoản</label>
              <select
                value={accountId}
                onChange={(e) => setAccountId(e.target.value)}
                disabled={loadingRefs}
                className="mt-1 block w-full rounded-lg border border-zinc-200 bg-white px-3 py-2 text-sm text-zinc-900 focus:border-emerald-600 focus:outline-none focus:ring-1 focus:ring-emerald-600"
              >
                <option value="">Tất cả tài khoản</option>
                {accounts.map((acc) => (
                  <option key={acc.id} value={acc.id}>
                    {acc.name} ({acc.currency})
                  </option>
                ))}
              </select>
            </div>

            {/* Category filter */}
            <div>
              <label className="block text-sm font-medium text-zinc-700">Danh mục</label>
              <select
                value={categoryId}
                onChange={(e) => setCategoryId(e.target.value)}
                disabled={loadingRefs}
                className="mt-1 block w-full rounded-lg border border-zinc-200 bg-white px-3 py-2 text-sm text-zinc-900 focus:border-emerald-600 focus:outline-none focus:ring-1 focus:ring-emerald-600"
              >
                <option value="">Tất cả danh mục</option>
                {categories.map((cat) => (
                  <option key={cat.id} value={cat.id}>
                    {cat.name} ({cat.type === "expense" ? "Chi tiêu" : "Thu nhập"})
                  </option>
                ))}
              </select>
            </div>

            {/* Transaction Type filter */}
            <div>
              <label className="block text-sm font-medium text-zinc-700">
                Loại giao dịch
              </label>
              <select
                value={type}
                onChange={(e) => setType(e.target.value)}
                className="mt-1 block w-full rounded-lg border border-zinc-200 bg-white px-3 py-2 text-sm text-zinc-900 focus:border-emerald-600 focus:outline-none focus:ring-1 focus:ring-emerald-600"
              >
                <option value="">Tất cả loại giao dịch</option>
                <option value="expense">Chi tiêu (Expense)</option>
                <option value="income">Thu nhập (Income)</option>
                <option value="transfer">Chuyển khoản (Transfer)</option>
              </select>
            </div>
          </div>

          {/* Scope Selector */}
          <div>
            <label className="block text-sm font-medium text-zinc-700">Phạm vi xuất</label>
            <div className="mt-2 flex gap-4">
              <label className="flex items-center gap-2 text-sm text-zinc-700">
                <input
                  type="radio"
                  name="scope"
                  value="FILTERED"
                  checked={scope === "FILTERED"}
                  onChange={() => setScope("FILTERED")}
                  className="text-emerald-600 focus:ring-emerald-600"
                />
                Theo bộ lọc đã chọn
              </label>

              <label className="flex items-center gap-2 text-sm text-zinc-700">
                <input
                  type="radio"
                  name="scope"
                  value="ALL"
                  checked={scope === "ALL"}
                  onChange={() => setScope("ALL")}
                  className="text-emerald-600 focus:ring-emerald-600"
                />
                Toàn bộ dữ liệu
              </label>
            </div>
          </div>

          {/* Submit button */}
          <div className="pt-2">
            <button
              type="submit"
              disabled={
                submitting ||
                (activeJob !== null && (activeJob.status === "QUEUED" || activeJob.status === "PROCESSING"))
              }
              className="inline-flex items-center justify-center gap-2 rounded-lg bg-emerald-600 px-5 py-2.5 text-sm font-medium text-white shadow-sm transition-colors hover:bg-emerald-700 disabled:opacity-50"
            >
              {submitting ? <Loader2 className="h-4 w-4 animate-spin" /> : <Download className="h-4 w-4" />}
              Bắt đầu xuất dữ liệu
            </button>
          </div>
        </form>
      </div>

      {/* Export History Section */}
      <div className="rounded-xl border border-zinc-200 bg-white p-6 shadow-sm">
        <div className="flex items-center justify-between">
          <div className="flex items-center gap-2">
            <History className="h-5 w-5 text-zinc-400" />
            <h2 className="text-base font-semibold text-zinc-900">
              Lịch sử các lần xuất gần đây
            </h2>
          </div>

          <button
            type="button"
            onClick={loadHistory}
            disabled={loadingHistory}
            className="inline-flex items-center gap-1.5 rounded-lg border border-zinc-200 px-3 py-1.5 text-xs font-medium text-zinc-600 hover:bg-zinc-50"
          >
            <RefreshCw className={`h-3.5 w-3.5 ${loadingHistory ? "animate-spin" : ""}`} />
            Làm mới
          </button>
        </div>

        {history.length === 0 ? (
          <div className="mt-6 rounded-lg border border-dashed border-zinc-200 py-8 text-center text-sm text-zinc-500">
            Chưa có lịch sử xuất dữ liệu nào.
          </div>
        ) : (
          <div className="mt-4 overflow-hidden rounded-lg border border-zinc-200">
            <div className="overflow-x-auto">
              <table className="w-full text-left text-sm">
                <thead className="border-b border-zinc-200 bg-zinc-50 text-xs font-semibold text-zinc-600">
                  <tr>
                    <th className="px-4 py-3">Thời gian tạo</th>
                    <th className="px-4 py-3">Loại</th>
                    <th className="px-4 py-3">Định dạng</th>
                    <th className="px-4 py-3 text-right">Số dòng</th>
                    <th className="px-4 py-3 text-right">Dung lượng</th>
                    <th className="px-4 py-3">Trạng thái</th>
                    <th className="px-4 py-3 text-right">Thao tác</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-zinc-200">
                  {history.map((item) => (
                    <tr key={item.jobId} className="hover:bg-zinc-50/50">
                      <td className="whitespace-nowrap px-4 py-3 text-zinc-700">
                        {new Date(item.createdAt).toLocaleString("vi-VN")}
                      </td>
                      <td className="px-4 py-3 text-zinc-700">
                        {item.exportType === "TRANSACTIONS" ? "Giao dịch" : item.exportType}
                      </td>
                      <td className="px-4 py-3">
                        <span className="inline-flex items-center rounded-md bg-zinc-100 px-2 py-0.5 text-xs font-medium text-zinc-700">
                          {item.format}
                        </span>
                      </td>
                      <td className="px-4 py-3 text-right tabular-nums text-zinc-700">
                        {item.rowCount != null ? item.rowCount.toLocaleString("vi-VN") : "—"}
                      </td>
                      <td className="px-4 py-3 text-right tabular-nums text-zinc-700">
                        {formatFileSize(item.fileSizeBytes)}
                      </td>
                      <td className="px-4 py-3">
                        <span
                          className={`inline-flex items-center rounded-full px-2 py-0.5 text-xs font-medium ${
                            item.status === "COMPLETED"
                              ? "bg-emerald-100 text-emerald-800"
                              : item.status === "FAILED"
                                ? "bg-rose-100 text-rose-800"
                                : item.status === "EXPIRED"
                                  ? "bg-zinc-100 text-zinc-600"
                                  : "bg-sky-100 text-sky-800"
                          }`}
                        >
                          {item.status === "COMPLETED" && "Hoàn thành"}
                          {item.status === "QUEUED" && "Đang chờ"}
                          {item.status === "PROCESSING" && "Đang xử lý"}
                          {item.status === "FAILED" && "Lỗi"}
                          {item.status === "EXPIRED" && "Đã hết hạn"}
                        </span>
                      </td>
                      <td className="px-4 py-3 text-right">
                        {item.status === "COMPLETED" ? (
                          <button
                            type="button"
                            onClick={() => handleDownload(item)}
                            disabled={downloadingJobId === item.jobId}
                            className="inline-flex items-center gap-1 text-xs font-medium text-emerald-600 hover:text-emerald-700 disabled:opacity-50"
                          >
                            {downloadingJobId === item.jobId ? (
                              <Loader2 className="h-3.5 w-3.5 animate-spin" />
                            ) : (
                              <Download className="h-3.5 w-3.5" />
                            )}
                            Tải về
                          </button>
                        ) : (
                          <span className="text-xs text-zinc-400">—</span>
                        )}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>
        )}
      </div>
    </div>
  );
}
