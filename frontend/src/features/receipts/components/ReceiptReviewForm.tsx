"use client";

import React, { useState, useRef, useImperativeHandle, forwardRef, useCallback, useSyncExternalStore } from "react";
import type { ReceiptDraft, ReceiptSnapshot, ReceiptDraftItem } from "../model";
import { useReceiptAutosave, AutosaveStatus } from "../hooks/useReceiptAutosave";
import { useOptionalI18n } from "../../../components/i18n-provider";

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

export interface ReceiptReviewFormHandle {
  safeLeave: () => Promise<boolean>;
  isDirty: () => boolean;
}

export const ReceiptReviewForm = forwardRef<ReceiptReviewFormHandle, ReceiptReviewFormProps>(
  function ReceiptReviewForm(
    {
      draft,
      accounts,
      categories,
      onSaveDraft,
      onConfirm,
      onDefer,
      onFocusField,
      activeField,
    },
    ref,
  ) {
    const { t } = useOptionalI18n();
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
    const [showDiscardConfirm, setShowDiscardConfirm] = useState(false);

    const isDirtyRef = useRef(false);
    const baseVersionRef = useRef(draft.version);
    const localRevisionRef = useRef(0);
    const hasInvalidInputRef = useRef(false);
    const [remoteConflictDraft, setRemoteConflictDraft] = useState<ReceiptDraft | null>(null);

    // Suggested recent account only if it matches currency
    const recentAccount = accounts.find((a) => a.isRecent && (!currency || a.currency === currency));

    if (!accountId && recentAccount) {
      setAccountId(recentAccount.id);
    }

    const handleAutosaveAck = useCallback((newVersion: number, ackRevision: number) => {
      baseVersionRef.current = newVersion;
      if (ackRevision >= localRevisionRef.current && !hasInvalidInputRef.current) {
        isDirtyRef.current = false;
      }
      setRemoteConflictDraft(null);
    }, []);

    const { status, errorMessage, scheduleSave, flush, version, resetVersion } = useReceiptAutosave({
      receiptId: draft.receiptId,
      initialVersion: draft.version,
      onSave: onSaveDraft,
      onAutosaveAck: handleAutosaveAck,
    });

    // Synchronize base snapshot and version safely when draft prop changes from server (H01)
    const subscribeDraftSync = useCallback(
      (onStoreChange: () => void) => {
        void onStoreChange;
        if (draft.version <= baseVersionRef.current) {
          return () => {};
        }

        const isCurrentlyDirty =
          isDirtyRef.current || status === "DIRTY" || status === "SAVING" || hasInvalidInputRef.current;

        if (!isCurrentlyDirty) {
          // Clean form: synchronously update both fields and base version to maintain snapshot alignment
          setMerchantName(draft.merchantName || "");
          setTransactionDate(draft.transactionDate || "");
          setCurrency(draft.currency || "");
          setTotalAmount(draft.totalAmount || "");
          setAccountId(draft.accountId || "");
          setCategoryId(draft.categoryId || "");
          setNote(draft.note || "");
          setItems(draft.items || []);
          baseVersionRef.current = draft.version;
          resetVersion(draft.version);
          localRevisionRef.current = 0;
          hasInvalidInputRef.current = false;
          setRemoteConflictDraft(null);
        } else {
          // Dirty form: retain local edits and prompt user for reconciliation instead of overriding or silently bumping version
          setRemoteConflictDraft(draft);
        }
        return () => {};
      },
      [draft, status, resetVersion],
    );
    useSyncExternalStore(subscribeDraftSync, () => null, () => null);

    // Protect against accidental window closing/reload when unsaved edits exist (H02)
    const subscribeBeforeUnload = useCallback(
      (onStoreChange: () => void) => {
        void onStoreChange;
        const handleBeforeUnload = (e: BeforeUnloadEvent) => {
          if (isDirtyRef.current || status === "DIRTY" || status === "SAVING" || hasInvalidInputRef.current) {
            e.preventDefault();
            e.returnValue = "";
          }
        };
        window.addEventListener("beforeunload", handleBeforeUnload);
        return () => window.removeEventListener("beforeunload", handleBeforeUnload);
      },
      [status],
    );
    useSyncExternalStore(subscribeBeforeUnload, () => null, () => null);

    const handleAcceptRemote = () => {
      if (!remoteConflictDraft) return;
      setMerchantName(remoteConflictDraft.merchantName || "");
      setTransactionDate(remoteConflictDraft.transactionDate || "");
      setCurrency(remoteConflictDraft.currency || "");
      setTotalAmount(remoteConflictDraft.totalAmount || "");
      setAccountId(remoteConflictDraft.accountId || "");
      setCategoryId(remoteConflictDraft.categoryId || "");
      setNote(remoteConflictDraft.note || "");
      setItems(remoteConflictDraft.items || []);
      baseVersionRef.current = remoteConflictDraft.version;
      resetVersion(remoteConflictDraft.version);
      isDirtyRef.current = false;
      hasInvalidInputRef.current = false;
      localRevisionRef.current = 0;
      setRemoteConflictDraft(null);
    };

    const handleDismissRemote = () => {
      setRemoteConflictDraft(null);
    };

    const handleFieldChange = (field: keyof ReceiptSnapshot, value: any) => {
      if (confirmError) setConfirmError(null);
      if (showDiscardConfirm) setShowDiscardConfirm(false);

      localRevisionRef.current += 1;
      isDirtyRef.current = true;

      if (field === "merchantName") {
        setMerchantName(value);
        const patchVal = typeof value === "string" && !value.trim() ? null : value;
        scheduleSave({ merchantName: patchVal });
      } else if (field === "transactionDate") {
        setTransactionDate(value);
        const patchVal = typeof value === "string" && !value.trim() ? null : value;
        scheduleSave({ transactionDate: patchVal });
      } else if (field === "currency") {
        setCurrency(value);
        const patchVal = typeof value === "string" && !value.trim() ? null : value;
        scheduleSave({ currency: patchVal });
      } else if (field === "totalAmount") {
        setTotalAmount(value);
        const str = String(value).trim();
        if (str === "") {
          // Cleared field sends null
          hasInvalidInputRef.current = false;
          scheduleSave({ totalAmount: null });
        } else if (str === "-" || str === "." || str === "-." || isNaN(Number(str)) || Number(str) < 0) {
          // Incomplete or invalid numeric input: mark invalid, defer network save, remain dirty
          hasInvalidInputRef.current = true;
        } else {
          hasInvalidInputRef.current = false;
          scheduleSave({ totalAmount: str });
        }
      } else if (field === "accountId") {
        setAccountId(value);
        const patchVal = typeof value === "string" && !value.trim() ? null : value;
        scheduleSave({ accountId: patchVal });
      } else if (field === "categoryId") {
        setCategoryId(value);
        const patchVal = typeof value === "string" && !value.trim() ? null : value;
        scheduleSave({ categoryId: patchVal });
      } else if (field === "note") {
        setNote(value);
        const patchVal = typeof value === "string" && !value.trim() ? null : value;
        scheduleSave({ note: patchVal });
      }
    };

    const handleConfirmClick = async () => {
      try {
        setIsSubmitting(true);
        setConfirmError(null);
        setShowDiscardConfirm(false);

        if (status === "SAVING") {
          setConfirmError("Đang lưu thay đổi, vui lòng đợi trong giây lát...");
          return;
        }

        if (status === "ERROR") {
          setConfirmError("Không thể ghi sổ khi chưa lưu được dữ liệu nháp mới nhất. Vui lòng thử lại.");
          return;
        }

        if (hasInvalidInputRef.current) {
          setConfirmError("Dữ liệu không hợp lệ. Vui lòng kiểm tra lại số tiền.");
          return;
        }

        if (status === "CONFLICT" || remoteConflictDraft) {
          setConfirmError("Có xung đột dữ liệu. Vui lòng giải quyết trước khi ghi sổ.");
          return;
        }

        if (!currency || !currency.trim()) {
          setConfirmError("Vui lòng chọn loại tiền tệ");
          return;
        }

        if (!accountId || !accountId.trim()) {
          setConfirmError("Vui lòng chọn tài khoản chi trả");
          return;
        }

        if (!transactionDate || !transactionDate.trim()) {
          setConfirmError("Vui lòng chọn ngày mua");
          return;
        }

        if (!totalAmount || !totalAmount.trim() || isNaN(Number(totalAmount)) || Number(totalAmount) <= 0) {
          setConfirmError("Vui lòng nhập tổng số tiền hợp lệ (> 0)");
          return;
        }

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
        isDirtyRef.current = false;
      } catch (err: any) {
        setConfirmError(err?.message || "Không thể xác nhận giao dịch");
      } finally {
        setIsSubmitting(false);
      }
    };

    const handleDeferClick = async () => {
      try {
        setIsSubmitting(true);
        setConfirmError(null);
        setShowDiscardConfirm(false);

        await flush();
        isDirtyRef.current = false;
        onDefer?.();
      } catch (err: any) {
        setConfirmError(
          `Không thể lưu bản nháp trước khi rời đi: ${err?.message || "Lỗi lưu"}. Bạn có thể thử lại hoặc chọn bỏ thay đổi.`,
        );
        setShowDiscardConfirm(true);
      } finally {
        setIsSubmitting(false);
      }
    };

    const handleDiscardAndLeave = () => {
      isDirtyRef.current = false;
      hasInvalidInputRef.current = false;
      onDefer?.();
    };

    useImperativeHandle(ref, () => ({
      safeLeave: async () => {
        if (!isDirtyRef.current && status !== "DIRTY" && status !== "SAVING" && !hasInvalidInputRef.current) {
          return true;
        }
        if (hasInvalidInputRef.current) {
          setConfirmError("Dữ liệu nhập chưa hợp lệ, vui lòng kiểm tra lại trước khi rời đi.");
          setShowDiscardConfirm(true);
          return false;
        }
        try {
          setIsSubmitting(true);
          setConfirmError(null);
          setShowDiscardConfirm(false);
          await flush();
          isDirtyRef.current = false;
          return true;
        } catch (err: any) {
          setConfirmError(
            `Không thể lưu bản nháp trước khi rời đi: ${err?.message || "Lỗi lưu"}. Bạn có thể thử lại hoặc chọn bỏ thay đổi.`,
          );
          setShowDiscardConfirm(true);
          return false;
        } finally {
          setIsSubmitting(false);
        }
      },
      isDirty: () => isDirtyRef.current || status === "DIRTY" || status === "SAVING" || hasInvalidInputRef.current,
    }));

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

      {remoteConflictDraft && (
        <div className="p-3 rounded-lg bg-amber-500/10 border border-amber-500/20 text-xs text-amber-800 space-y-2">
          <p className="font-semibold">
            Hóa đơn đã được cập nhật ở nơi khác (phiên bản {remoteConflictDraft.version}).
          </p>
          <p>Dữ liệu trên máy chủ đã thay đổi. Bạn có muốn tải lại dữ liệu mới hay giữ chỉnh sửa hiện tại?</p>
          <div className="flex items-center gap-2 pt-1">
            <button
              type="button"
              onClick={handleAcceptRemote}
              disabled={isSubmitting}
              className="px-2.5 py-1 rounded bg-amber-600 text-white font-medium hover:bg-amber-700 transition-colors disabled:opacity-50"
            >
              Tải lại dữ liệu mới
            </button>
            <button
              type="button"
              onClick={handleDismissRemote}
              disabled={isSubmitting}
              className="px-2.5 py-1 rounded border border-amber-300 text-amber-800 font-medium hover:bg-amber-500/20 transition-colors disabled:opacity-50"
            >
              Giữ chỉnh sửa của tôi
            </button>
          </div>
        </div>
      )}

      {errorMessage && (
        <div className="p-3 rounded-lg bg-amber-500/10 border border-amber-500/20 text-xs text-amber-700">
          {errorMessage}
        </div>
      )}

      {confirmError && (
        <div className="p-3 rounded-lg bg-red-500/10 border border-red-500/20 text-xs text-red-600 space-y-2">
          <p>{confirmError}</p>
          {showDiscardConfirm && (
            <div className="flex items-center gap-2 pt-1">
              <button
                type="button"
                onClick={handleDeferClick}
                disabled={isSubmitting}
                className="px-2.5 py-1 rounded bg-red-600 text-white font-medium hover:bg-red-700 transition-colors disabled:opacity-50"
              >
                Thử lưu lại
              </button>
              <button
                type="button"
                onClick={handleDiscardAndLeave}
                disabled={isSubmitting}
                className="px-2.5 py-1 rounded border border-red-300 text-red-700 font-medium hover:bg-red-500/20 transition-colors disabled:opacity-50"
              >
                Bỏ thay đổi và rời đi
              </button>
            </div>
          )}
        </div>
      )}

      {draft.validationWarnings && draft.validationWarnings.length > 0 && (() => {
        // Categorize warnings into known codes and remainder
        const hasUnsupportedLocale = draft.validationWarnings.some(
          (w) => w === "UNSUPPORTED_LOCALE" || w.includes("UNSUPPORTED_LOCALE"),
        );
        const hasNeedsReview = draft.validationWarnings.some(
          (w) => w === "NEEDS_REVIEW" || w.includes("NEEDS_REVIEW"),
        );
        const hasMultiPage = draft.validationWarnings.some(
          (w) => w === "MULTI_PAGE_UNSUPPORTED" || w.includes("MULTI_PAGE_UNSUPPORTED"),
        );
        const isRecognized = (w: string) =>
          w === "UNSUPPORTED_LOCALE" ||
          w.includes("UNSUPPORTED_LOCALE") ||
          w === "NEEDS_REVIEW" ||
          w.includes("NEEDS_REVIEW") ||
          w === "MULTI_PAGE_UNSUPPORTED" ||
          w.includes("MULTI_PAGE_UNSUPPORTED");
        const remainingWarnings = draft.validationWarnings.filter((w) => !isRecognized(w));
        return (
          <div className="space-y-2">
            {/* UNSUPPORTED_LOCALE: distinct amber banner — no retry button */}
            {hasUnsupportedLocale && (
              <div className="p-3 rounded-lg bg-amber-100 border border-amber-200 text-xs text-amber-800">
                <span className="font-semibold">
                  {t("receiptOcr.warnings.UNSUPPORTED_LOCALE")}
                </span>
              </div>
            )}
            {/* NEEDS_REVIEW: amber notice */}
            {hasNeedsReview && (
              <div className="p-3 rounded-lg bg-amber-500/10 border border-amber-500/20 text-xs text-amber-800">
                {t("receiptOcr.warnings.NEEDS_REVIEW")}
              </div>
            )}
            {/* MULTI_PAGE_UNSUPPORTED: muted notice */}
            {hasMultiPage && (
              <div className="p-3 rounded-lg bg-[var(--color-surface-subtle)] border border-[var(--color-border-subtle)] text-xs text-[var(--color-text-muted)]">
                {t("receiptOcr.warnings.MULTI_PAGE_UNSUPPORTED")}
              </div>
            )}
            {/* Remaining unrecognised warnings */}
            {remainingWarnings.length > 0 && (
              <div className="p-3 rounded-lg bg-[var(--color-surface-subtle)] border border-[var(--color-border-subtle)] text-xs text-[var(--color-text-muted)] space-y-1">
                <span className="font-semibold text-[var(--color-text-secondary)]">
                  {t("receiptOcr.warnings.reviewNotice") || "Lưu ý kiểm tra:"}
                </span>
                <ul className="list-disc list-inside space-y-0.5">
                  {remainingWarnings.map((w, i) => (
                    <li key={i}>{w}</li>
                  ))}
                </ul>
              </div>
            )}
          </div>
        );
      })()}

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
              disabled={isSubmitting}
              className="text-xs text-[var(--color-primary)] hover:underline disabled:opacity-50"
            >
              Xem trên ảnh
            </button>
          </div>
          <input
            id="field-merchantName"
            type="text"
            value={merchantName}
            disabled={isSubmitting}
            onChange={(e) => handleFieldChange("merchantName", e.target.value)}
            onFocus={() => onFocusField?.("merchantName")}
            placeholder="Tên cửa hàng hoặc nhà cung cấp"
            className="w-full px-3 py-2 text-sm rounded-lg border border-[var(--color-border-subtle)] bg-[var(--color-surface)] text-[var(--color-text-primary)] focus:outline-none focus:border-[var(--color-primary)] disabled:opacity-60 disabled:cursor-not-allowed"
          />
        </div>

        {/* Total Amount */}
        <div>
          <div className="flex items-center justify-between mb-1">
            <label htmlFor="field-totalAmount" className="text-sm font-medium text-[var(--color-text-primary)]">
              Tổng tiền *
            </label>
            <button
              type="button"
              onClick={() => onFocusField?.("totalAmount")}
              disabled={isSubmitting}
              className="text-xs text-[var(--color-primary)] hover:underline disabled:opacity-50"
            >
              Xem trên ảnh
            </button>
          </div>
          <input
            id="field-totalAmount"
            type="text"
            value={totalAmount}
            disabled={isSubmitting}
            onChange={(e) => handleFieldChange("totalAmount", e.target.value)}
            onFocus={() => onFocusField?.("totalAmount")}
            placeholder="0"
            className="w-full px-3 py-2 text-sm font-semibold rounded-lg border border-[var(--color-border-subtle)] bg-[var(--color-surface)] text-[var(--color-text-primary)] focus:outline-none focus:border-[var(--color-primary)] disabled:opacity-60 disabled:cursor-not-allowed"
          />
        </div>

        {/* Currency */}
        <div>
          <div className="flex items-center justify-between mb-1">
            <label htmlFor="field-currency" className="text-sm font-medium text-[var(--color-text-primary)]">
              Tiền tệ *
            </label>
          </div>
          <select
            id="field-currency"
            value={currency}
            disabled={isSubmitting}
            onChange={(e) => handleFieldChange("currency", e.target.value)}
            onFocus={() => onFocusField?.("currency")}
            className="w-full px-3 py-2 text-sm rounded-lg border border-[var(--color-border-subtle)] bg-[var(--color-surface)] text-[var(--color-text-primary)] focus:outline-none focus:border-[var(--color-primary)] disabled:opacity-60 disabled:cursor-not-allowed"
          >
            <option value="">-- Chọn tiền tệ --</option>
            <option value="JPY">JPY (¥)</option>
            <option value="VND">VND (₫)</option>
            <option value="USD">USD ($)</option>
          </select>
          {/* Currency provenance note: shown when JPY is set but no evidence item covers the currency field */}
          {currency === "JPY" &&
            !draft.evidence?.some((ev) => ev.fieldPath === "currency") && (
              <p className="mt-1 text-xs text-[var(--color-text-muted)]">
                {t("receiptOcr.warnings.currencyDefaulted")}
              </p>
            )}
        </div>

        {/* Transaction Date */}
        <div>
          <div className="flex items-center justify-between mb-1">
            <label htmlFor="field-transactionDate" className="text-sm font-medium text-[var(--color-text-primary)]">
              Ngày mua *
            </label>
            <button
              type="button"
              onClick={() => onFocusField?.("transactionDate")}
              disabled={isSubmitting}
              className="text-xs text-[var(--color-primary)] hover:underline disabled:opacity-50"
            >
              Xem trên ảnh
            </button>
          </div>
          <input
            id="field-transactionDate"
            type="date"
            value={transactionDate}
            disabled={isSubmitting}
            onChange={(e) => handleFieldChange("transactionDate", e.target.value)}
            onFocus={() => onFocusField?.("transactionDate")}
            className="w-full px-3 py-2 text-sm rounded-lg border border-[var(--color-border-subtle)] bg-[var(--color-surface)] text-[var(--color-text-primary)] focus:outline-none focus:border-[var(--color-primary)] disabled:opacity-60 disabled:cursor-not-allowed"
          />
        </div>

        {/* Account Selection */}
        <div>
          <div className="flex items-center justify-between mb-1">
            <label htmlFor="field-accountId" className="text-sm font-medium text-[var(--color-text-primary)]">
              Tài khoản chi trả *
            </label>
            {recentAccount?.id === accountId && (
              <span className="text-[10px] px-1.5 py-0.5 rounded bg-[var(--color-surface-subtle)] text-[var(--color-text-muted)] border border-[var(--color-border-subtle)]">
                Dùng gần đây
              </span>
            )}
          </div>
          <select
            id="field-accountId"
            value={accountId}
            disabled={isSubmitting}
            onChange={(e) => handleFieldChange("accountId", e.target.value)}
            className="w-full px-3 py-2 text-sm rounded-lg border border-[var(--color-border-subtle)] bg-[var(--color-surface)] text-[var(--color-text-primary)] focus:outline-none focus:border-[var(--color-primary)] disabled:opacity-60 disabled:cursor-not-allowed"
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
            <label htmlFor="field-categoryId" className="text-sm font-medium text-[var(--color-text-primary)]">
              Danh mục chi tiêu
            </label>
          </div>
          <select
            id="field-categoryId"
            value={categoryId}
            disabled={isSubmitting}
            onChange={(e) => handleFieldChange("categoryId", e.target.value)}
            className="w-full px-3 py-2 text-sm rounded-lg border border-[var(--color-border-subtle)] bg-[var(--color-surface)] text-[var(--color-text-primary)] focus:outline-none focus:border-[var(--color-primary)] disabled:opacity-60 disabled:cursor-not-allowed"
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
          <label htmlFor="field-note" className="block text-sm font-medium text-[var(--color-text-primary)] mb-1">
            Ghi chú
          </label>
          <input
            id="field-note"
            type="text"
            value={note}
            disabled={isSubmitting}
            onChange={(e) => handleFieldChange("note", e.target.value)}
            placeholder="Thêm ghi chú giao dịch"
            className="w-full px-3 py-2 text-sm rounded-lg border border-[var(--color-border-subtle)] bg-[var(--color-surface)] text-[var(--color-text-primary)] focus:outline-none focus:border-[var(--color-primary)] disabled:opacity-60 disabled:cursor-not-allowed"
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
          disabled={isSubmitting}
          className="px-4 py-2 rounded-lg text-sm text-[var(--color-text-secondary)] hover:bg-[var(--color-surface-hover)] border border-[var(--color-border-subtle)] transition-colors min-h-[44px] disabled:opacity-50 disabled:cursor-not-allowed"
        >
          Để sau
        </button>
        <button
          type="button"
          onClick={handleConfirmClick}
          disabled={isSubmitting || !totalAmount || !transactionDate || !accountId || !currency}
          className="px-5 py-2 rounded-lg text-sm font-semibold bg-[var(--color-primary)] hover:bg-[var(--color-primary-hover)] text-[var(--color-primary-contrast)] disabled:opacity-50 disabled:cursor-not-allowed transition-colors min-h-[44px]"
        >
          {isSubmitting ? "Đang ghi..." : "Ghi chi tiêu và tiếp"}
        </button>
      </div>
    </div>
  );
});
