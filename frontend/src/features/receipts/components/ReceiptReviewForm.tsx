"use client";

import React, { useState, useEffect } from "react";
import type { ReceiptDraft, ReceiptSnapshot, ReceiptDraftItem } from "../model";
import { useReceiptAutosave, AutosaveStatus } from "../hooks/useReceiptAutosave";

export interface AccountOption {
  id: string;
  name: string;
  currency: string;
  isRecent?: boolean;
}

export interface CategoryOption {
  id: string;
  name: string;
  type?: string;
}

export interface ReceiptReviewFormProps {
  draft: ReceiptDraft;
  accounts: AccountOption[];
  categories: CategoryOption[];
  onSaveDraft: (patch: Partial<ReceiptSnapshot>, version: number) => Promise<{ version: number }>;
  onConfirm: (snapshot: ReceiptSnapshot, version: number) => Promise<void>;
  onDefer?: () => void;
  onFocusField?: (fieldPath: string) => void;
  activeField?: string | null;
}

export function ReceiptReviewForm({
  draft,
  accounts,
  categories,
  onSaveDraft,
  onConfirm,
  onDefer,
  onFocusField,
  activeField,
}: ReceiptReviewFormProps) {
  const [merchantName, setMerchantName] = useState(draft.merchantName || "");
  const [transactionDate, setTransactionDate] = useState(draft.transactionDate || "");
  const [currency, setCurrency] = useState(draft.currency || "");
  const [totalAmount, setTotalAmount] = useState(draft.totalAmount || "");
  const [accountId, setAccountId] = useState(draft.accountId || "");
  const [categoryId, setCategoryId] = useState(draft.categoryId || "");
  const [note, setNote] = useState(draft.note || "");
  const [items, setItems] = useState<ReceiptDraftItem[]>(draft.items || []);
  const [showItems, setShowItems] = useState(false);
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [confirmError, setConfirmError] = useState<string | null>(null);

  // Suggested recent account only if it matches currency
  const recentAccount = accounts.find((a) => a.isRecent && (!currency || a.currency === currency));

  useEffect(() => {
    if (!accountId && recentAccount) {
      setAccountId(recentAccount.id);
    }
  }, [accountId, recentAccount]);

  const { status, errorMessage, scheduleSave, flush, version } = useReceiptAutosave({
    receiptId: draft.receiptId,
    initialVersion: draft.version,
    onSave: onSaveDraft,
  });

  const handleFieldChange = (field: keyof ReceiptSnapshot, value: any) => {
    if (field === "merchantName") setMerchantName(value);
    if (field === "transactionDate") setTransactionDate(value);
    if (field === "currency") setCurrency(value);
    if (field === "totalAmount") setTotalAmount(value);
    if (field === "accountId") setAccountId(value);
    if (field === "categoryId") setCategoryId(value);
    if (field === "note") setNote(value);

    scheduleSave({ [field]: value });
  };

  const handleConfirmClick = async () => {
    try {
      setIsSubmitting(true);
      setConfirmError(null);

      // Wait for any pending autosave to complete and get the updated version
      const { version: latestVersion } = await flush();

      const snapshot: ReceiptSnapshot = {
        merchantName: merchantName.trim() || null,
        transactionDate: transactionDate.trim() || null,
        currency: currency.trim() || null,
        totalAmount: totalAmount.trim() || null,
        accountId: accountId.trim() || null,
        categoryId: categoryId.trim() || null,
        note: note.trim() || null,
        items,
      };

      await onConfirm(snapshot, latestVersion ?? version);
    } catch (err: any) {
      setConfirmError(err?.message || "Không thể xác nhận giao dịch");
    } finally {
      setIsSubmitting(false);
    }
  };

  const handleDeferClick = async () => {
    try {
      await flush();
    } catch {
      // Proceed even if background save errors
    }
    onDefer?.();
  };

  const getStatusBadge = (s: AutosaveStatus) => {
    switch (s) {
      case "SAVING":
        return <span className="text-xs text-[var(--color-text-muted)] animate-pulse">Đang lưu...</span>;
      case "SAVED":
        return <span className="text-xs text-[var(--color-text-secondary)]">Đã lưu</span>;
      case "DIRTY":
        return <span className="text-xs text-[var(--color-text-muted)]">Chưa lưu</span>;
      case "CONFLICT":
        return <span className="text-xs text-amber-600 font-medium">Xung đột dữ liệu</span>;
      case "ERROR":
        return <span className="text-xs text-red-600 font-medium">Lỗi lưu</span>;
    }
  };

  return (
    <div className="space-y-6">
      <div className="flex items-center justify-between pb-3 border-b border-[var(--color-border-subtle)]">
        <div>
          <h2 className="text-lg font-bold text-[var(--color-text-primary)]">Kiểm tra thông tin</h2>
          <p className="text-xs text-[var(--color-text-muted)]">Chỉnh sửa và xác nhận chi tiêu vào sổ</p>
        </div>
        <div className="flex items-center gap-2">
          {getStatusBadge(status)}
        </div>
      </div>

      {errorMessage && (
        <div className="p-3 rounded-lg bg-amber-500/10 border border-amber-500/20 text-xs text-amber-700">
          {errorMessage}
        </div>
      )}

      {confirmError && (
        <div className="p-3 rounded-lg bg-red-500/10 border border-red-500/20 text-xs text-red-600">
          {confirmError}
        </div>
      )}

      {draft.validationWarnings && draft.validationWarnings.length > 0 && (
        <div className="p-3 rounded-lg bg-[var(--color-surface-subtle)] border border-[var(--color-border-subtle)] text-xs text-[var(--color-text-muted)] space-y-1">
          <span className="font-semibold text-[var(--color-text-secondary)]">Lưu ý kiểm tra:</span>
          <ul className="list-disc list-inside space-y-0.5">
            {draft.validationWarnings.map((w, i) => (
              <li key={i}>{w}</li>
            ))}
          </ul>
        </div>
      )}

      <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
        {/* Merchant Name */}
        <div className="sm:col-span-2">
          <div className="flex items-center justify-between mb-1">
            <label className="text-sm font-medium text-[var(--color-text-primary)]">
              Cửa hàng / Người bán
            </label>
            <button
              type="button"
              onClick={() => onFocusField?.("merchantName")}
              className="text-xs text-[var(--color-primary)] hover:underline"
            >
              Xem trên ảnh
            </button>
          </div>
          <input
            type="text"
            value={merchantName}
            onChange={(e) => handleFieldChange("merchantName", e.target.value)}
            onFocus={() => onFocusField?.("merchantName")}
            placeholder="Tên cửa hàng hoặc nhà cung cấp"
            className="w-full px-3 py-2 text-sm rounded-lg border border-[var(--color-border-subtle)] bg-[var(--color-surface)] text-[var(--color-text-primary)] focus:outline-none focus:border-[var(--color-primary)]"
          />
        </div>

        {/* Total Amount */}
        <div>
          <div className="flex items-center justify-between mb-1">
            <label className="text-sm font-medium text-[var(--color-text-primary)]">
              Tổng tiền *
            </label>
            <button
              type="button"
              onClick={() => onFocusField?.("totalAmount")}
              className="text-xs text-[var(--color-primary)] hover:underline"
            >
              Xem trên ảnh
            </button>
          </div>
          <input
            type="text"
            value={totalAmount}
            onChange={(e) => handleFieldChange("totalAmount", e.target.value)}
            onFocus={() => onFocusField?.("totalAmount")}
            placeholder="0"
            className="w-full px-3 py-2 text-sm font-semibold rounded-lg border border-[var(--color-border-subtle)] bg-[var(--color-surface)] text-[var(--color-text-primary)] focus:outline-none focus:border-[var(--color-primary)]"
          />
        </div>

        {/* Currency */}
        <div>
          <div className="flex items-center justify-between mb-1">
            <label className="text-sm font-medium text-[var(--color-text-primary)]">
              Tiền tệ *
            </label>
          </div>
          <select
            value={currency}
            onChange={(e) => handleFieldChange("currency", e.target.value)}
            onFocus={() => onFocusField?.("currency")}
            className="w-full px-3 py-2 text-sm rounded-lg border border-[var(--color-border-subtle)] bg-[var(--color-surface)] text-[var(--color-text-primary)] focus:outline-none focus:border-[var(--color-primary)]"
          >
            <option value="JPY">JPY (¥)</option>
            <option value="VND">VND (₫)</option>
            <option value="USD">USD ($)</option>
          </select>
        </div>

        {/* Transaction Date */}
        <div>
          <div className="flex items-center justify-between mb-1">
            <label className="text-sm font-medium text-[var(--color-text-primary)]">
              Ngày mua *
            </label>
            <button
              type="button"
              onClick={() => onFocusField?.("transactionDate")}
              className="text-xs text-[var(--color-primary)] hover:underline"
            >
              Xem trên ảnh
            </button>
          </div>
          <input
            type="date"
            value={transactionDate}
            onChange={(e) => handleFieldChange("transactionDate", e.target.value)}
            onFocus={() => onFocusField?.("transactionDate")}
            className="w-full px-3 py-2 text-sm rounded-lg border border-[var(--color-border-subtle)] bg-[var(--color-surface)] text-[var(--color-text-primary)] focus:outline-none focus:border-[var(--color-primary)]"
          />
        </div>

        {/* Account Selection */}
        <div>
          <div className="flex items-center justify-between mb-1">
            <label className="text-sm font-medium text-[var(--color-text-primary)]">
              Tài khoản chi trả *
            </label>
            {recentAccount?.id === accountId && (
              <span className="text-[10px] px-1.5 py-0.5 rounded bg-[var(--color-surface-subtle)] text-[var(--color-text-muted)] border border-[var(--color-border-subtle)]">
                Dùng gần đây
              </span>
            )}
          </div>
          <select
            value={accountId}
            onChange={(e) => handleFieldChange("accountId", e.target.value)}
            className="w-full px-3 py-2 text-sm rounded-lg border border-[var(--color-border-subtle)] bg-[var(--color-surface)] text-[var(--color-text-primary)] focus:outline-none focus:border-[var(--color-primary)]"
          >
            <option value="">Chọn tài khoản</option>
            {accounts.map((acc) => (
              <option key={acc.id} value={acc.id}>
                {acc.name} ({acc.currency})
              </option>
            ))}
          </select>
        </div>

        {/* Category Selection */}
        <div className="sm:col-span-2">
          <div className="flex items-center justify-between mb-1">
            <label className="text-sm font-medium text-[var(--color-text-primary)]">
              Danh mục chi tiêu
            </label>
          </div>
          <select
            value={categoryId}
            onChange={(e) => handleFieldChange("categoryId", e.target.value)}
            className="w-full px-3 py-2 text-sm rounded-lg border border-[var(--color-border-subtle)] bg-[var(--color-surface)] text-[var(--color-text-primary)] focus:outline-none focus:border-[var(--color-primary)]"
          >
            <option value="">Chọn danh mục</option>
            {categories.map((cat) => (
              <option key={cat.id} value={cat.id}>
                {cat.name}
              </option>
            ))}
          </select>
        </div>

        {/* Note */}
        <div className="sm:col-span-2">
          <label className="block text-sm font-medium text-[var(--color-text-primary)] mb-1">
            Ghi chú
          </label>
          <input
            type="text"
            value={note}
            onChange={(e) => handleFieldChange("note", e.target.value)}
            placeholder="Thêm ghi chú giao dịch"
            className="w-full px-3 py-2 text-sm rounded-lg border border-[var(--color-border-subtle)] bg-[var(--color-surface)] text-[var(--color-text-primary)] focus:outline-none focus:border-[var(--color-primary)]"
          />
        </div>
      </div>

      {/* Items accordion */}
      {items.length > 0 && (
        <div className="border border-[var(--color-border-subtle)] rounded-lg overflow-hidden">
          <button
            type="button"
            onClick={() => setShowItems(!showItems)}
            className="w-full flex items-center justify-between p-3 bg-[var(--color-surface-subtle)] text-sm font-medium text-[var(--color-text-primary)] hover:bg-[var(--color-surface-hover)] transition-colors min-h-[44px]"
          >
            <span>Hàng hóa & dịch vụ ({items.length} mục)</span>
            <span>{showItems ? "▲" : "▼"}</span>
          </button>
          {showItems && (
            <div className="p-3 divide-y divide-[var(--color-border-subtle)] space-y-2">
              {items.map((it, idx) => (
                <div key={idx} className="pt-2 first:pt-0 flex items-center justify-between text-xs">
                  <div className="truncate mr-2">
                    <span className="font-medium text-[var(--color-text-primary)]">{it.label}</span>
                    {it.quantity && <span className="text-[var(--color-text-muted)] ml-1.5">x{it.quantity}</span>}
                  </div>
                  <span className="font-mono text-[var(--color-text-primary)]">
                    {it.amount} {currency}
                  </span>
                </div>
              ))}
            </div>
          )}
        </div>
      )}

      {/* Action buttons */}
      <div className="flex items-center justify-end gap-3 pt-4 border-t border-[var(--color-border-subtle)]">
        <button
          type="button"
          onClick={handleDeferClick}
          className="px-4 py-2 rounded-lg text-sm text-[var(--color-text-secondary)] hover:bg-[var(--color-surface-hover)] border border-[var(--color-border-subtle)] transition-colors min-h-[44px]"
        >
          Để sau
        </button>
        <button
          type="button"
          onClick={handleConfirmClick}
          disabled={isSubmitting || !totalAmount || !transactionDate || !accountId}
          className="px-5 py-2 rounded-lg text-sm font-semibold bg-[var(--color-primary)] hover:bg-[var(--color-primary-hover)] text-[var(--color-primary-contrast)] disabled:opacity-50 transition-colors min-h-[44px]"
        >
          {isSubmitting ? "Đang ghi..." : "Ghi chi tiêu và tiếp"}
        </button>
      </div>
    </div>
  );
}
