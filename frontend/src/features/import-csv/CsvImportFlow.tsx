"use client";

import { useEffect, useState, useTransition, useCallback } from "react";
import Link from "next/link";
import { useNotification } from "../../components/notification-provider";
import { listAccounts, type Account } from "../accounts";
import { listCategories, type Category } from "../categories";
import { uploadCsvFile, updateMapping, commitImport, listImportHistory, downloadErrorReport } from "./api";
import type {
  CsvUploadResponse,
  CsvColumnMapping,
  UnmatchedFieldStrategy,
  CsvCommitResponse,
  CsvImportSession,
} from "./model";

type Step = "upload" | "mapping" | "completed";

export function CsvImportFlow() {
  const notification = useNotification();
  const [isPending, startTransition] = useTransition();

  // Current Step
  const [step, setStep] = useState<Step>("upload");

  // Step 1: Upload state
  const [dragOver, setDragOver] = useState(false);
  const [uploadResult, setUploadResult] = useState<CsvUploadResponse | null>(null);

  // Step 2: Mapping configuration
  const [mapping, setMapping] = useState<CsvColumnMapping>({});
  const [unmatchedStrategy, setUnmatchedStrategy] = useState<UnmatchedFieldStrategy>("STRICT");
  const [targetAccountId, setTargetAccountId] = useState<string>("");
  const [targetCategoryId, setTargetCategoryId] = useState<string>("");

  // References
  const [accounts, setAccounts] = useState<Account[]>([]);
  const [categories, setCategories] = useState<Category[]>([]);

  // Step 3: Commit result
  const [commitResult, setCommitResult] = useState<CsvCommitResponse | null>(null);

  // History list
  const [history, setHistory] = useState<CsvImportSession[]>([]);

  const loadDependencies = useCallback(async () => {
    try {
      const [accs, cats, hist] = await Promise.all([listAccounts(), listCategories(), listImportHistory(10)]);
      setAccounts(accs);
      setCategories(cats);
      setHistory(hist.items || []);
    } catch {
      // Ignored non-critical load failure
    }
  }, []);

  useEffect(() => {
    loadDependencies();
  }, [loadDependencies]);

  const handleFileUpload = async (file: File) => {
    if (!file.name.toLowerCase().endsWith(".csv") && !file.name.toLowerCase().endsWith(".txt")) {
      notification.error("Vui lòng chọn file định dạng CSV hoặc TXT");
      return;
    }

    startTransition(async () => {
      try {
        const res = await uploadCsvFile(file);
        setUploadResult(res);
        setMapping(res.suggestedMapping || {});
        setStep("mapping");
        notification.success(
          `Đã đọc file thành công (${res.detectedEncoding}, ${res.estimatedTotalRows} dòng)`,
        );
      } catch (err: unknown) {
        notification.error(err instanceof Error ? err.message : "Tải file thất bại");
      }
    });
  };

  const handleCommit = async () => {
    if (!uploadResult) return;

    startTransition(async () => {
      try {
        // Step 1: Save mapping configuration
        await updateMapping(uploadResult.sessionId, {
          mapping,
          unmatchedStrategy,
          targetAccountId: targetAccountId || null,
          targetCategoryId: targetCategoryId || null,
        });

        // Step 2: Execute commit
        const res = await commitImport(uploadResult.sessionId);
        setCommitResult(res);
        setStep("completed");

        notification.success(`Đã import thành công ${res.importedCount} giao dịch!`);

        // Refresh history
        const hist = await listImportHistory(10);
        setHistory(hist.items || []);
      } catch (err: unknown) {
        notification.error(err instanceof Error ? err.message : "Thực hiện import thất bại");
      }
    });
  };

  const handleDownloadError = async (sessionId: string) => {
    try {
      const blob = await downloadErrorReport(sessionId);
      const url = window.URL.createObjectURL(blob);
      const a = document.createElement("a");
      a.href = url;
      a.download = `import_errors_${sessionId.slice(0, 8)}.csv`;
      document.body.appendChild(a);
      a.click();
      window.URL.revokeObjectURL(url);
      document.body.removeChild(a);
      notification.info("Đang tải xuống file báo cáo lỗi CSV...");
    } catch (err: unknown) {
      notification.error(err instanceof Error ? err.message : "Không thể tải file báo cáo lỗi");
    }
  };

  const handleReset = () => {
    setUploadResult(null);
    setMapping({});
    setCommitResult(null);
    setStep("upload");
  };

  return (
    <div className="space-y-6">
      {/* Header */}
      <div>
        <h1 className="text-xl font-bold tracking-tight text-[var(--color-text-base)]">
          Import dữ liệu từ file CSV
        </h1>
        <p className="mt-1 text-sm text-[var(--color-text-muted)]">
          Tải lên bảng sao kê ngân hàng, thẻ tín dụng hoặc ứng dụng sổ thu chi để chuyển đổi thành giao dịch
          Kakeibo.
        </p>
      </div>

      {/* Stepper indicator */}
      <div className="flex items-center gap-2 text-sm font-medium">
        <span
          className={`flex h-7 w-7 items-center justify-center rounded-full ${
            step === "upload"
              ? "bg-[var(--color-primary)] text-white"
              : "bg-[var(--color-surface-muted)] text-[var(--color-text-muted)]"
          }`}
        >
          1
        </span>
        <span
          className={step === "upload" ? "text-[var(--color-text-base)]" : "text-[var(--color-text-muted)]"}
        >
          Chọn file
        </span>
        <span className="text-[var(--color-border-strong)]">──</span>
        <span
          className={`flex h-7 w-7 items-center justify-center rounded-full ${
            step === "mapping"
              ? "bg-[var(--color-primary)] text-white"
              : "bg-[var(--color-surface-muted)] text-[var(--color-text-muted)]"
          }`}
        >
          2
        </span>
        <span
          className={step === "mapping" ? "text-[var(--color-text-base)]" : "text-[var(--color-text-muted)]"}
        >
          Ghép cột & Cấu hình
        </span>
        <span className="text-[var(--color-border-strong)]">──</span>
        <span
          className={`flex h-7 w-7 items-center justify-center rounded-full ${
            step === "completed"
              ? "bg-[var(--color-primary)] text-white"
              : "bg-[var(--color-surface-muted)] text-[var(--color-text-muted)]"
          }`}
        >
          3
        </span>
        <span
          className={
            step === "completed" ? "text-[var(--color-text-base)]" : "text-[var(--color-text-muted)]"
          }
        >
          Kết quả
        </span>
      </div>

      {/* STEP 1: UPLOAD */}
      {step === "upload" && (
        <div className="card space-y-4 p-6">
          <div
            onDragOver={(e) => {
              e.preventDefault();
              setDragOver(true);
            }}
            onDragLeave={() => setDragOver(false)}
            onDrop={(e) => {
              e.preventDefault();
              setDragOver(false);
              const file = e.dataTransfer.files?.[0];
              if (file) handleFileUpload(file);
            }}
            className={`flex flex-col items-center justify-center rounded-xl border-2 border-dashed p-10 text-center transition ${
              dragOver
                ? "border-[var(--color-primary)] bg-[var(--color-surface-muted)]"
                : "border-[var(--color-border-subtle)] hover:border-[var(--color-border-strong)]"
            }`}
          >
            <div className="flex h-12 w-12 items-center justify-center rounded-full bg-[var(--color-surface-muted)] text-xl">
              📄
            </div>
            <h3 className="mt-3 text-sm font-semibold text-[var(--color-text-base)]">
              Kéo thả file CSV vào đây, hoặc click để chọn file
            </h3>
            <p className="mt-1 text-xs text-[var(--color-text-muted)]">
              Hỗ trợ mã hóa UTF-8, Shift-JIS (Excel Nhật Bản), EUC-JP và tự động nhận diện dấu phân cách
            </p>
            <label className="btn-secondary mt-4 cursor-pointer">
              <span>Chọn file từ máy tính</span>
              <input
                type="file"
                accept=".csv,.txt"
                className="hidden"
                disabled={isPending}
                onChange={(e) => {
                  const file = e.target.files?.[0];
                  if (file) handleFileUpload(file);
                }}
              />
            </label>
          </div>
        </div>
      )}

      {/* STEP 2: MAPPING & PREVIEW */}
      {step === "mapping" && uploadResult && (
        <div className="space-y-6">
          {/* File summary */}
          <div className="card flex flex-wrap items-center justify-between gap-4 p-4">
            <div className="text-sm">
              <span className="font-semibold text-[var(--color-text-base)]">Encoding:</span>{" "}
              <span className="rounded bg-[var(--color-surface-muted)] px-2 py-0.5 font-mono text-xs">
                {uploadResult.detectedEncoding}
              </span>{" "}
              <span className="ml-3 font-semibold text-[var(--color-text-base)]">Phân cách:</span>{" "}
              <span className="rounded bg-[var(--color-surface-muted)] px-2 py-0.5 font-mono text-xs">
                {uploadResult.detectedDelimiter === "\t" ? "TAB" : `"${uploadResult.detectedDelimiter}"`}
              </span>{" "}
              <span className="ml-3 font-semibold text-[var(--color-text-base)]">Ước tính:</span>{" "}
              <span>{uploadResult.estimatedTotalRows} dòng</span>
            </div>
            <button
              onClick={handleReset}
              className="text-xs font-medium text-[var(--color-text-muted)] hover:underline"
            >
              Chọn file khác
            </button>
          </div>

          {/* Mapping settings card */}
          <div className="card space-y-4 p-6">
            <h2 className="text-base font-semibold text-[var(--color-text-base)]">
              Ghép các cột dữ liệu từ CSV
            </h2>
            <p className="text-xs text-[var(--color-text-muted)]">
              Chọn cột tương ứng từ file của bạn. Kakeibo đã tự động phát hiện và gợi ý sẵn bên dưới.
            </p>

            <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-3">
              {/* Ngày giao dịch */}
              <div>
                <label className="label-sm mb-1 block">
                  Ngày giao dịch <span className="text-red-500">*</span>
                </label>
                <select
                  value={mapping.txnDateColumn || ""}
                  onChange={(e) => setMapping({ ...mapping, txnDateColumn: e.target.value || null })}
                  className="input-field w-full text-sm"
                >
                  <option value="">-- Chưa chọn --</option>
                  {uploadResult.headers.map((h) => (
                    <option key={h} value={h}>
                      {h}
                    </option>
                  ))}
                </select>
              </div>

              {/* Số tiền chung */}
              <div>
                <label className="label-sm mb-1 block">Cột Số tiền (Tổng hợp)</label>
                <select
                  value={mapping.amountColumn || ""}
                  onChange={(e) => setMapping({ ...mapping, amountColumn: e.target.value || null })}
                  className="input-field w-full text-sm"
                >
                  <option value="">-- Không dùng --</option>
                  {uploadResult.headers.map((h) => (
                    <option key={h} value={h}>
                      {h}
                    </option>
                  ))}
                </select>
              </div>

              {/* Cột Chi tiêu riêng */}
              <div>
                <label className="label-sm mb-1 block">Cột Số tiền Chi tiêu (Nếu có cột riêng)</label>
                <select
                  value={mapping.expenseAmountColumn || ""}
                  onChange={(e) => setMapping({ ...mapping, expenseAmountColumn: e.target.value || null })}
                  className="input-field w-full text-sm"
                >
                  <option value="">-- Không dùng --</option>
                  {uploadResult.headers.map((h) => (
                    <option key={h} value={h}>
                      {h}
                    </option>
                  ))}
                </select>
              </div>

              {/* Cột Thu nhập riêng */}
              <div>
                <label className="label-sm mb-1 block">Cột Số tiền Thu nhập (Nếu có cột riêng)</label>
                <select
                  value={mapping.incomeAmountColumn || ""}
                  onChange={(e) => setMapping({ ...mapping, incomeAmountColumn: e.target.value || null })}
                  className="input-field w-full text-sm"
                >
                  <option value="">-- Không dùng --</option>
                  {uploadResult.headers.map((h) => (
                    <option key={h} value={h}>
                      {h}
                    </option>
                  ))}
                </select>
              </div>

              {/* Loại giao dịch */}
              <div>
                <label className="label-sm mb-1 block">Cột Loại (Chi tiêu / Thu nhập / Chuyển khoản)</label>
                <select
                  value={mapping.typeColumn || ""}
                  onChange={(e) => setMapping({ ...mapping, typeColumn: e.target.value || null })}
                  className="input-field w-full text-sm"
                >
                  <option value="">-- Không dùng --</option>
                  {uploadResult.headers.map((h) => (
                    <option key={h} value={h}>
                      {h}
                    </option>
                  ))}
                </select>
              </div>

              {/* Tài khoản */}
              <div>
                <label className="label-sm mb-1 block">Cột Tài khoản nguồn / Ví</label>
                <select
                  value={mapping.accountColumn || ""}
                  onChange={(e) => setMapping({ ...mapping, accountColumn: e.target.value || null })}
                  className="input-field w-full text-sm"
                >
                  <option value="">-- Không dùng --</option>
                  {uploadResult.headers.map((h) => (
                    <option key={h} value={h}>
                      {h}
                    </option>
                  ))}
                </select>
              </div>

              {/* Danh mục */}
              <div>
                <label className="label-sm mb-1 block">Cột Danh mục</label>
                <select
                  value={mapping.categoryColumn || ""}
                  onChange={(e) => setMapping({ ...mapping, categoryColumn: e.target.value || null })}
                  className="input-field w-full text-sm"
                >
                  <option value="">-- Không dùng --</option>
                  {uploadResult.headers.map((h) => (
                    <option key={h} value={h}>
                      {h}
                    </option>
                  ))}
                </select>
              </div>

              {/* Đối tác / Cửa hàng */}
              <div>
                <label className="label-sm mb-1 block">Cột Đối tác / Nơi mua sắm</label>
                <select
                  value={mapping.counterpartyColumn || ""}
                  onChange={(e) => setMapping({ ...mapping, counterpartyColumn: e.target.value || null })}
                  className="input-field w-full text-sm"
                >
                  <option value="">-- Không dùng --</option>
                  {uploadResult.headers.map((h) => (
                    <option key={h} value={h}>
                      {h}
                    </option>
                  ))}
                </select>
              </div>

              {/* Ghi chú */}
              <div>
                <label className="label-sm mb-1 block">Cột Ghi chú / Nội dung</label>
                <select
                  value={mapping.noteColumn || ""}
                  onChange={(e) => setMapping({ ...mapping, noteColumn: e.target.value || null })}
                  className="input-field w-full text-sm"
                >
                  <option value="">-- Không dùng --</option>
                  {uploadResult.headers.map((h) => (
                    <option key={h} value={h}>
                      {h}
                    </option>
                  ))}
                </select>
              </div>
            </div>

            <hr className="border-[var(--color-border-subtle)] my-4" />

            {/* Strategy & Defaults */}
            <div className="grid grid-cols-1 gap-4 sm:grid-cols-3">
              {/* Unmatched Strategy */}
              <div>
                <label className="label-sm mb-1 block">Xử lý tài khoản / danh mục chưa có</label>
                <select
                  value={unmatchedStrategy}
                  onChange={(e) => setUnmatchedStrategy(e.target.value as UnmatchedFieldStrategy)}
                  className="input-field w-full text-sm font-medium"
                >
                  <option value="STRICT">Lọc dòng lỗi thành Report CSV riêng (Khuyên dùng)</option>
                  <option value="AUTO_CREATE">Tự động tạo mới tài khoản/danh mục</option>
                </select>
              </div>

              {/* Fallback account */}
              <div>
                <label className="label-sm mb-1 block">
                  Tài khoản mặc định (Nếu file không có cột tài khoản)
                </label>
                <select
                  value={targetAccountId}
                  onChange={(e) => setTargetAccountId(e.target.value)}
                  className="input-field w-full text-sm"
                >
                  <option value="">-- Chọn tài khoản mặc định --</option>
                  {accounts.map((a) => (
                    <option key={a.id} value={a.id}>
                      {a.name} ({a.type})
                    </option>
                  ))}
                </select>
              </div>

              {/* Fallback category */}
              <div>
                <label className="label-sm mb-1 block">
                  Danh mục mặc định (Nếu file không có cột danh mục)
                </label>
                <select
                  value={targetCategoryId}
                  onChange={(e) => setTargetCategoryId(e.target.value)}
                  className="input-field w-full text-sm"
                >
                  <option value="">-- Chọn danh mục mặc định --</option>
                  {categories.map((c) => (
                    <option key={c.id} value={c.id}>
                      {c.name} ({c.type === "expense" ? "Chi tiêu" : "Thu nhập"})
                    </option>
                  ))}
                </select>
              </div>
            </div>
          </div>

          {/* Sample preview table */}
          <div className="card space-y-3 p-6">
            <h3 className="text-sm font-semibold text-[var(--color-text-base)]">
              Xem trước 10 dòng mẫu từ file
            </h3>
            <div className="overflow-x-auto rounded border border-[var(--color-border-subtle)]">
              <table className="w-full text-left text-xs">
                <thead className="bg-[var(--color-surface-muted)] text-[var(--color-text-muted)]">
                  <tr>
                    <th className="p-2.5">#</th>
                    {uploadResult.headers.map((h, i) => (
                      <th key={i} className="p-2.5 whitespace-nowrap">
                        {h}
                      </th>
                    ))}
                  </tr>
                </thead>
                <tbody className="divide-y divide-[var(--color-border-subtle)]">
                  {uploadResult.previewRows.map((row, rIdx) => (
                    <tr key={rIdx} className="hover:bg-[var(--color-surface-muted)]/50">
                      <td className="p-2.5 font-mono text-[var(--color-text-muted)]">{rIdx + 1}</td>
                      {row.map((cell, cIdx) => (
                        <td key={cIdx} className="p-2.5 whitespace-nowrap">
                          {cell}
                        </td>
                      ))}
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>

          {/* Action buttons */}
          <div className="flex justify-end gap-3">
            <button onClick={handleReset} className="btn-secondary text-sm">
              Hủy bỏ
            </button>
            <button
              onClick={handleCommit}
              disabled={isPending || !mapping.txnDateColumn}
              className="btn-primary text-sm font-medium"
            >
              {isPending ? "Đang xử lý import..." : "Xác nhận Import vào Sổ"}
            </button>
          </div>
        </div>
      )}

      {/* STEP 3: RESULT SUMMARY */}
      {step === "completed" && commitResult && (
        <div className="card space-y-6 p-6">
          <div className="flex items-center gap-3">
            <div className="flex h-12 w-12 items-center justify-center rounded-full bg-emerald-100 text-emerald-600 text-2xl dark:bg-emerald-950 dark:text-emerald-400">
              ✓
            </div>
            <div>
              <h2 className="text-base font-bold text-[var(--color-text-base)]">
                Hoàn tất quá trình Import!
              </h2>
              <p className="text-xs text-[var(--color-text-muted)]">
                Dữ liệu hợp lệ đã được ghi nhận trực tiếp vào sổ giao dịch.
              </p>
            </div>
          </div>

          <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
            <div className="rounded-lg border border-emerald-200 bg-emerald-50/50 p-4 dark:border-emerald-900 dark:bg-emerald-950/30">
              <span className="text-xs font-semibold text-emerald-800 dark:text-emerald-300">
                Giao dịch thành công
              </span>
              <div className="mt-1 text-2xl font-extrabold text-emerald-600 dark:text-emerald-400">
                {commitResult.importedCount}
              </div>
            </div>

            <div className="rounded-lg border border-amber-200 bg-amber-50/50 p-4 dark:border-amber-900 dark:bg-amber-950/30">
              <span className="text-xs font-semibold text-amber-800 dark:text-amber-300">
                Dòng lỗi hoặc không khớp
              </span>
              <div className="mt-1 text-2xl font-extrabold text-amber-600 dark:text-amber-400">
                {commitResult.errorCount}
              </div>
            </div>
          </div>

          {/* Download error report banner */}
          {commitResult.errorReportAvailable && (
            <div className="flex flex-wrap items-center justify-between gap-4 rounded-lg border border-[var(--color-border-strong)] bg-[var(--color-surface-muted)] p-4">
              <div className="text-sm">
                <div className="font-semibold text-[var(--color-text-base)]">
                  Có {commitResult.errorCount} dòng dữ liệu bị lỗi được tách riêng
                </div>
                <p className="text-xs text-[var(--color-text-muted)]">
                  Tải file Error Report CSV để xem chi tiết lý do và chỉnh sửa trước khi import lại.
                </p>
              </div>
              <button
                onClick={() => handleDownloadError(commitResult.sessionId)}
                className="btn-primary text-xs"
              >
                📥 Tải file báo cáo lỗi CSV
              </button>
            </div>
          )}

          <div className="flex flex-wrap justify-between gap-3 pt-2">
            <button onClick={handleReset} className="btn-secondary text-sm">
              Import file khác
            </button>
            <Link href="/transactions" className="btn-primary text-sm">
              Xem danh sách giao dịch →
            </Link>
          </div>
        </div>
      )}

      {/* History table */}
      {history.length > 0 && (
        <div className="card space-y-4 p-6">
          <h2 className="text-base font-semibold text-[var(--color-text-base)]">Lịch sử Import gần đây</h2>
          <div className="overflow-x-auto rounded border border-[var(--color-border-subtle)]">
            <table className="w-full text-left text-xs">
              <thead className="bg-[var(--color-surface-muted)] text-[var(--color-text-muted)]">
                <tr>
                  <th className="p-3">File</th>
                  <th className="p-3">Thời gian</th>
                  <th className="p-3">Trạng thái</th>
                  <th className="p-3">Thành công</th>
                  <th className="p-3">Lỗi</th>
                  <th className="p-3 text-right">Báo cáo lỗi</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-[var(--color-border-subtle)]">
                {history.map((item) => (
                  <tr key={item.sessionId} className="hover:bg-[var(--color-surface-muted)]/50">
                    <td className="p-3 font-medium text-[var(--color-text-base)]">{item.originalFilename}</td>
                    <td className="p-3 text-[var(--color-text-muted)]">
                      {new Date(item.createdAt).toLocaleString("vi-VN")}
                    </td>
                    <td className="p-3">
                      <span
                        className={`rounded px-2 py-0.5 text-[10px] font-bold ${
                          item.status === "COMMITTED"
                            ? "bg-emerald-100 text-emerald-700 dark:bg-emerald-950 dark:text-emerald-300"
                            : "bg-gray-100 text-gray-700 dark:bg-gray-800 dark:text-gray-300"
                        }`}
                      >
                        {item.status}
                      </span>
                    </td>
                    <td className="p-3 font-semibold text-emerald-600">
                      {item.committedCount ?? item.validRows ?? 0}
                    </td>
                    <td className="p-3 font-semibold text-amber-600">
                      {item.skippedCount ?? item.errorRows ?? 0}
                    </td>
                    <td className="p-3 text-right">
                      {item.hasErrorReport ? (
                        <button
                          onClick={() => handleDownloadError(item.sessionId)}
                          className="font-medium text-[var(--color-primary)] hover:underline"
                        >
                          Tải CSV lỗi
                        </button>
                      ) : (
                        <span className="text-[var(--color-text-muted)]">-</span>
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
  );
}
