"use client";

import { Calendar, Check, CircleAlert, ScanSearch, ScanText, Store, X } from "lucide-react";

import React, {
  useState,
  useRef,
  useImperativeHandle,
  forwardRef,
  useCallback,
  useSyncExternalStore,
} from "react";
import {
  extractDateCandidates,
  extractMerchantCandidates,
  matchesDateEvidence,
  matchesMerchantEvidence,
} from "../evidence";
import type { ReceiptDraft, ReceiptDraftItem, ReceiptEvidenceItem, ReceiptSnapshot } from "../model";
import { useReceiptAutosave, AutosaveStatus } from "../hooks/useReceiptAutosave";
import { Button } from "../../../components/ui/button";
import { TextField, SelectField } from "../../../components/ui/field";
import { presentApiError } from "../../../lib/api-error";
import { useOptionalI18n } from "../../../components/i18n-provider";

function inlineFieldError(message: string | undefined) {
  return message ? (
    <span className="inline-flex items-start gap-1.5">
      <CircleAlert aria-hidden="true" className="mt-0.5 size-4 shrink-0" />
      <span>{message}</span>
    </span>
  ) : undefined;
}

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
  onFocusField?: (fieldPath: string, value?: string) => void;
  onShowEvidence?: (fieldPath: string) => void;
  onPreviewEvidence?: (item: ReceiptEvidenceItem | null) => void;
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
      onShowEvidence,
      onPreviewEvidence,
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
    const [attemptedConfirm, setAttemptedConfirm] = useState(false);
    const fieldErrors = {
      currency: attemptedConfirm && !currency.trim() ? t("receiptOcr.review.selectCurrency") : undefined,
      accountId:
        attemptedConfirm && !accountId.trim() ? t("receiptOcr.detail.errors.selectAccount") : undefined,
      transactionDate:
        attemptedConfirm && !transactionDate.trim() ? t("receiptOcr.review.selectDate") : undefined,
      totalAmount:
        attemptedConfirm &&
        (!totalAmount.trim() || !Number.isFinite(Number(totalAmount)) || Number(totalAmount) <= 0)
          ? t("receiptOcr.review.selectTotal")
          : undefined,
    };
    const invalidFieldClass =
      "!border-[var(--color-error-400)] !bg-[var(--color-error-50)] focus:!border-[var(--color-error-600)] focus:!ring-[rgba(233,103,103,0.16)]";
    const [showDiscardConfirm, setShowDiscardConfirm] = useState(false);

    const isDirtyRef = useRef(false);
    const baseVersionRef = useRef(draft.version);
    const localRevisionRef = useRef(0);
    const hasInvalidInputRef = useRef(false);
    const [remoteConflictDraft, setRemoteConflictDraft] = useState<ReceiptDraft | null>(null);
    const [merchantOpen, setMerchantOpen] = useState(false);
    const [merchantFilterActive, setMerchantFilterActive] = useState(false);
    const [merchantHiIndex, setMerchantHiIndex] = useState(-1);
    const [datePopoverOpen, setDatePopoverOpen] = useState(false);
    const merchantWrapRef = useRef<HTMLDivElement>(null);
    const merchantInputRef = useRef<HTMLInputElement>(null);
    const dateWrapRef = useRef<HTMLDivElement>(null);

    const merchantCandidates = extractMerchantCandidates(draft.evidence, 5);
    const dateCandidates = extractDateCandidates(draft.evidence, 3);
    const normalizedQuery = merchantName.trim().toLocaleLowerCase();
    const isExactMerchantMatch = merchantCandidates.some((c) =>
      matchesMerchantEvidence(c.value, merchantName),
    );
    const filteredMerchantCandidates =
      !merchantFilterActive || !normalizedQuery || isExactMerchantMatch
        ? merchantCandidates
        : merchantCandidates.filter((c) => c.value.toLocaleLowerCase().includes(normalizedQuery));
    const showMerchantDropdown = merchantOpen && merchantCandidates.length > 0 && !isSubmitting;
    const showDatePopover = datePopoverOpen && dateCandidates.length > 1 && !isSubmitting;

    const subscribeOutsideClick = useCallback(() => {
      const handlePointerDown = (event: MouseEvent) => {
        const target = event.target as Node | null;
        if (merchantWrapRef.current && target && !merchantWrapRef.current.contains(target)) {
          setMerchantOpen(false);
          setMerchantHiIndex(-1);
          onPreviewEvidence?.(null);
        }
        if (dateWrapRef.current && target && !dateWrapRef.current.contains(target)) {
          setDatePopoverOpen(false);
          onPreviewEvidence?.(null);
        }
      };
      document.addEventListener("mousedown", handlePointerDown);
      return () => document.removeEventListener("mousedown", handlePointerDown);
    }, [onPreviewEvidence]);
    useSyncExternalStore(
      subscribeOutsideClick,
      () => null,
      () => null,
    );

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
    useSyncExternalStore(
      subscribeDraftSync,
      () => null,
      () => null,
    );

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
    useSyncExternalStore(
      subscribeBeforeUnload,
      () => null,
      () => null,
    );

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
      if (field === "merchantName") onFocusField?.("merchantName", String(value));
      else if (["totalAmount", "transactionDate"].includes(field)) onFocusField?.("");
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
      setAttemptedConfirm(true);
      try {
        setIsSubmitting(true);
        setConfirmError(null);
        setShowDiscardConfirm(false);

        if (status === "SAVING") {
          setConfirmError(t("receiptOcr.review.saving"));
          return;
        }

        if (status === "ERROR") {
          setConfirmError(t("receiptOcr.review.saveBeforePost"));
          return;
        }

        if (status === "CONFLICT" || remoteConflictDraft) {
          setConfirmError(t("receiptOcr.review.resolveConflict"));
          return;
        }

        if (
          !currency.trim() ||
          !accountId.trim() ||
          !transactionDate.trim() ||
          !totalAmount.trim() ||
          !Number.isFinite(Number(totalAmount)) ||
          Number(totalAmount) <= 0 ||
          hasInvalidInputRef.current
        ) {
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
      } catch (err: unknown) {
        const failure = presentApiError(err, t);
        setConfirmError(failure.code ? failure.description : t("receiptOcr.detail.errors.confirmDraft"));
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
      } catch {
        setConfirmError(t("receiptOcr.review.saveBeforeLeave"));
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
          setConfirmError(t("receiptOcr.review.invalid"));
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
        } catch {
          setConfirmError(t("receiptOcr.review.saveBeforeLeave"));
          setShowDiscardConfirm(true);
          return false;
        } finally {
          setIsSubmitting(false);
        }
      },
      isDirty: () =>
        isDirtyRef.current || status === "DIRTY" || status === "SAVING" || hasInvalidInputRef.current,
    }));

    const getStatusBadge = (s: AutosaveStatus) => {
      switch (s) {
        case "SAVING":
          return (
            <span className="text-xs text-[var(--color-text-muted)] animate-pulse">
              {t("receiptOcr.review.saving")}
            </span>
          );
        case "SAVED":
          return (
            <span className="text-xs text-[var(--color-text-secondary)]">{t("receiptOcr.review.saved")}</span>
          );
        case "DIRTY":
          return (
            <span className="text-xs text-[var(--color-text-muted)]">{t("receiptOcr.review.unsaved")}</span>
          );
        case "CONFLICT":
          return (
            <span className="text-xs text-amber-600 font-medium">{t("receiptOcr.review.conflict")}</span>
          );
        case "ERROR":
          return (
            <span className="text-xs text-red-600 font-medium">{t("receiptOcr.review.saveFailed")}</span>
          );
      }
    };

    return (
      <div className="receipt-review-form @container min-w-0 space-y-5">
        <div className="flex items-center justify-between pb-3 border-b border-[var(--color-border-subtle)]">
          <div>
            <h2 className="text-lg font-bold text-[var(--color-text-primary)]">
              {t("receiptOcr.review.title")}
            </h2>
          </div>
          <div className="flex items-center gap-2">{getStatusBadge(status)}</div>
        </div>

        {remoteConflictDraft && (
          <div className="p-3 rounded-lg bg-amber-500/10 border border-amber-500/20 text-xs text-amber-800 space-y-2">
            <p>{t("receiptOcr.review.conflictMessage")}</p>
            <div className="flex flex-wrap items-center gap-2 pt-1">
              <Button
                type="button"
                onClick={handleAcceptRemote}
                disabled={isSubmitting}
                variant="secondary"
                size="sm"
                className="max-w-full !whitespace-normal"
              >
                {t("receiptOcr.review.reload")}
              </Button>
              <Button
                type="button"
                onClick={handleDismissRemote}
                disabled={isSubmitting}
                variant="secondary"
                size="sm"
                className="max-w-full !whitespace-normal"
              >
                {t("receiptOcr.review.keep")}
              </Button>
            </div>
          </div>
        )}

        {errorMessage && (
          <div className="p-3 rounded-lg bg-amber-500/10 border border-amber-500/20 text-xs text-amber-700">
            {errorMessage}
          </div>
        )}

        {confirmError && (
          <div
            role="alert"
            className="p-3 rounded-lg bg-red-500/10 border border-red-500/20 text-xs text-red-600 space-y-2"
          >
            <p>{confirmError}</p>
            {showDiscardConfirm && (
              <div className="flex flex-wrap items-center gap-2 pt-1">
                <Button
                  type="button"
                  onClick={handleDeferClick}
                  disabled={isSubmitting}
                  variant="secondary"
                  size="sm"
                  className="max-w-full !whitespace-normal"
                >
                  {t("receiptOcr.review.retrySave")}
                </Button>
                <Button
                  type="button"
                  onClick={handleDiscardAndLeave}
                  disabled={isSubmitting}
                  variant="secondary"
                  size="sm"
                  className="max-w-full !whitespace-normal"
                >
                  {t("receiptOcr.review.discardLeave")}
                </Button>
              </div>
            )}
          </div>
        )}

        {draft.validationWarnings &&
          draft.validationWarnings.length > 0 &&
          (() => {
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
                    <span className="font-semibold">{t("receiptOcr.warnings.UNSUPPORTED_LOCALE")}</span>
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
                      {t("receiptOcr.warnings.reviewNotice")}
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

        <div className="grid min-w-0 grid-cols-1 gap-x-4 gap-y-2 @min-[28rem]:grid-cols-2">
          {/* Merchant Name (zero-layout-shift floating combobox) */}
          <div className="@min-[28rem]:col-span-2" ref={merchantWrapRef}>
            <div className="mb-1 flex min-h-11 min-w-0 items-center justify-start gap-2 lg:min-h-9">
              <label
                htmlFor="field-merchantName"
                className="text-sm font-medium text-[var(--color-text-primary)]"
              >
                {t("receiptOcr.detail.fields.merchant")}
              </label>
              {onShowEvidence &&
                draft.evidence?.some(
                  (item) =>
                    item.fieldPath === "merchantName" &&
                    matchesMerchantEvidence(item.extractedText, merchantName),
                ) && (
                  <Button
                    type="button"
                    size="sm"
                    variant="ghost"
                    disabled={isSubmitting}
                    className="h-11 w-11 !px-0 !text-[var(--color-primary-800)] lg:h-9 lg:w-9"
                    aria-label={t("receiptOcr.review.evidence")}
                    title={t("receiptOcr.review.evidence")}
                    onClick={() => onShowEvidence("merchantName")}
                  >
                    <ScanSearch aria-hidden="true" className="size-4" />
                  </Button>
                )}
            </div>
            <div className={`relative h-[50px] ${showMerchantDropdown ? "z-40" : "z-10"}`}>
              <div
                className={
                  showMerchantDropdown
                    ? "absolute inset-x-0 top-0 z-40 rounded-2xl border border-[var(--color-border-default)] bg-[var(--color-surface-default)] shadow-[0_12px_32px_rgba(17,19,18,0.14),0_2px_8px_rgba(17,19,18,0.06)]"
                    : "relative rounded-[14px] border border-[var(--color-border-strong)] bg-[var(--color-surface-default)] transition-[border-color,box-shadow] focus-within:border-[var(--color-primary)] focus-within:ring-4 focus-within:ring-[var(--focus-ring)]"
                }
              >
                <div className="flex h-[50px] items-center gap-2 pl-3 pr-2">
                  <Store
                    aria-hidden="true"
                    className={`size-4 shrink-0 ${
                      showMerchantDropdown
                        ? "text-[var(--color-primary-800)]"
                        : "text-[var(--color-text-muted)]"
                    }`}
                  />
                  <TextField
                    wrapperClassName="h-full min-w-0 flex-1"
                    ref={merchantInputRef}
                    id="field-merchantName"
                    type="text"
                    role="combobox"
                    autoComplete="off"
                    aria-expanded={showMerchantDropdown}
                    aria-controls="merchant-candidate-listbox"
                    aria-autocomplete="list"
                    value={merchantName}
                    disabled={isSubmitting}
                    placeholder={t("receiptOcr.review.merchant")}
                    onFocus={() => {
                      setDatePopoverOpen(false);
                      setMerchantOpen(true);
                      setMerchantFilterActive(false);
                      setMerchantHiIndex(-1);
                      onFocusField?.("merchantName", merchantName);
                    }}
                    onChange={(e) => {
                      const nextValue = e.target.value;
                      handleFieldChange("merchantName", nextValue);
                      setMerchantOpen(true);
                      setMerchantFilterActive(true);
                      setMerchantHiIndex(0);
                      onFocusField?.("merchantName", nextValue);
                      onPreviewEvidence?.(null);
                    }}
                    onKeyDown={(e) => {
                      if (!showMerchantDropdown) return;
                      const count = Math.max(1, filteredMerchantCandidates.length);
                      if (e.key === "ArrowDown") {
                        e.preventDefault();
                        const next = (merchantHiIndex + 1) % count;
                        setMerchantHiIndex(next);
                        onPreviewEvidence?.(filteredMerchantCandidates[next]?.evidence ?? null);
                      } else if (e.key === "ArrowUp") {
                        e.preventDefault();
                        const next = (merchantHiIndex - 1 + count) % count;
                        setMerchantHiIndex(next);
                        onPreviewEvidence?.(filteredMerchantCandidates[next]?.evidence ?? null);
                      } else if (
                        e.key === "Enter" &&
                        merchantHiIndex >= 0 &&
                        filteredMerchantCandidates[merchantHiIndex]
                      ) {
                        e.preventDefault();
                        const chosen = filteredMerchantCandidates[merchantHiIndex].value;
                        handleFieldChange("merchantName", chosen);
                        onFocusField?.("merchantName", chosen);
                        setMerchantOpen(false);
                        setMerchantFilterActive(false);
                        setMerchantHiIndex(-1);
                        onPreviewEvidence?.(null);
                      } else if (e.key === "Escape") {
                        setMerchantOpen(false);
                        setMerchantFilterActive(false);
                        setMerchantHiIndex(-1);
                        onPreviewEvidence?.(null);
                      }
                    }}
                    className="h-full rounded-none border-none bg-transparent p-0 shadow-none focus:ring-0 text-base text-[var(--color-text-strong)] outline-none placeholder:text-[var(--color-text-muted)] disabled:cursor-not-allowed disabled:opacity-60"
                  />
                  {merchantName && !isSubmitting && (showMerchantDropdown || merchantOpen) && (
                    <button
                      type="button"
                      aria-label={t("receiptOcr.review.clearMerchant")}
                      onMouseDown={(e) => {
                        e.preventDefault();
                        handleFieldChange("merchantName", "");
                        onFocusField?.("merchantName", "");
                        setMerchantOpen(true);
                        setMerchantFilterActive(false);
                        setMerchantHiIndex(-1);
                        onPreviewEvidence?.(null);
                        merchantInputRef.current?.focus();
                      }}
                      className="inline-flex size-8 shrink-0 items-center justify-center rounded-full text-[var(--color-text-muted)] transition-colors hover:bg-[var(--color-surface-muted)] hover:text-[var(--color-text-strong)]"
                    >
                      <X aria-hidden="true" className="size-4" />
                    </button>
                  )}
                </div>

                {showMerchantDropdown && (
                  <>
                    <div className="mx-3 h-px bg-[var(--color-border-subtle)]" />
                    <ul
                      id="merchant-candidate-listbox"
                      role="listbox"
                      aria-label={t("receiptOcr.detail.fields.merchant")}
                      className="py-1.5"
                    >
                      {filteredMerchantCandidates.length > 0 ? (
                        filteredMerchantCandidates.map((cand, idx) => {
                          const isSelected = matchesMerchantEvidence(cand.value, merchantName);
                          const isHighlighted = idx === merchantHiIndex;
                          const confText =
                            cand.confidenceScore !== null
                              ? `${Math.round(cand.confidenceScore * 100)}%`
                              : null;
                          const subLabel =
                            idx === 0 && !normalizedQuery
                              ? confText
                                ? `${t("receiptOcr.review.suggested")} · ${confText}`
                                : t("receiptOcr.review.suggested")
                              : confText
                                ? `${t("receiptOcr.review.ocrCandidate")} · ${confText}`
                                : t("receiptOcr.review.ocrCandidate");
                          return (
                            <li
                              key={`${cand.evidence.id}-${cand.value}`}
                              role="option"
                              aria-selected={isSelected}
                            >
                              <button
                                type="button"
                                onMouseEnter={() => {
                                  setMerchantHiIndex(idx);
                                  onPreviewEvidence?.(cand.evidence);
                                }}
                                onMouseLeave={() => onPreviewEvidence?.(null)}
                                onMouseDown={(e) => {
                                  e.preventDefault();
                                  handleFieldChange("merchantName", cand.value);
                                  onFocusField?.("merchantName", cand.value);
                                  setMerchantOpen(false);
                                  setMerchantFilterActive(false);
                                  setMerchantHiIndex(-1);
                                  onPreviewEvidence?.(null);
                                }}
                                className={`flex min-h-[42px] w-full items-center gap-2.5 px-3.5 py-2 text-left text-sm transition-colors ${
                                  isHighlighted
                                    ? "bg-[var(--color-surface-muted)]"
                                    : "hover:bg-[var(--color-surface-muted)]"
                                }`}
                              >
                                <ScanText
                                  aria-hidden="true"
                                  className="size-4 shrink-0 text-[var(--color-text-muted)]"
                                />
                                <span className="min-w-0 flex-1 truncate">
                                  <span className="font-medium text-[var(--color-text-strong)]">
                                    {cand.value}
                                  </span>{" "}
                                  <span className="text-xs text-[var(--color-text-muted)]">— {subLabel}</span>
                                </span>
                                {isSelected && (
                                  <Check
                                    aria-hidden="true"
                                    className="size-4 shrink-0 text-[var(--color-primary-800)]"
                                  />
                                )}
                              </button>
                            </li>
                          );
                        })
                      ) : (
                        <li role="option" aria-selected="true">
                          <button
                            type="button"
                            onMouseDown={(e) => {
                              e.preventDefault();
                              setMerchantOpen(false);
                              setMerchantHiIndex(-1);
                              onPreviewEvidence?.(null);
                            }}
                            className="flex min-h-[42px] w-full items-center gap-2.5 px-3.5 py-2 text-left text-sm text-[var(--color-text-secondary)] hover:bg-[var(--color-surface-muted)]"
                          >
                            <Check
                              aria-hidden="true"
                              className="size-4 shrink-0 text-[var(--color-text-muted)]"
                            />
                            <span className="min-w-0 flex-1 truncate">
                              {t("receiptOcr.review.useCustom", { value: merchantName.trim() })}
                            </span>
                          </button>
                        </li>
                      )}
                    </ul>
                    <div className="flex items-center justify-between border-t border-[var(--color-border-subtle)] px-3.5 py-1.5 text-[11px] text-[var(--color-text-muted)]">
                      <span>{t("receiptOcr.review.candidatesKeyboardHint")}</span>
                      <span>{filteredMerchantCandidates.length}</span>
                    </div>
                  </>
                )}
              </div>
            </div>
          </div>

          {/* Transaction Date */}
          <div className="min-w-0 @min-[28rem]:col-span-2" ref={dateWrapRef}>
            <div className="mb-1 flex min-h-11 min-w-0 items-center justify-start gap-2 lg:min-h-9">
              <label
                htmlFor="field-transactionDate"
                className="text-sm font-medium text-[var(--color-text-primary)]"
              >
                {t("receiptOcr.detail.fields.date")}
              </label>
              {onShowEvidence &&
                draft.evidence?.some(
                  (item) =>
                    item.fieldPath === "transactionDate" &&
                    matchesDateEvidence(item.extractedText, transactionDate),
                ) && (
                  <Button
                    type="button"
                    size="sm"
                    variant="ghost"
                    disabled={isSubmitting}
                    className="h-11 w-11 !px-0 !text-[var(--color-primary-800)] lg:h-9 lg:w-9"
                    aria-label={t("receiptOcr.review.evidence")}
                    title={t("receiptOcr.review.evidence")}
                    onClick={() => onShowEvidence("transactionDate")}
                  >
                    <ScanSearch aria-hidden="true" className="size-4" />
                  </Button>
                )}
            </div>
            <div className={`relative ${showDatePopover ? "z-30" : ""}`}>
              <TextField
                id="field-transactionDate"
                error={inlineFieldError(fieldErrors.transactionDate)}
                aria-required="true"
                type="date"
                wrapperClassName="min-w-0 max-w-full"
                style={{ WebkitAppearance: "none", minWidth: 0, maxWidth: "100%" }}
                value={transactionDate}
                disabled={isSubmitting}
                onChange={(e) => {
                  const nextValue = e.target.value;
                  handleFieldChange("transactionDate", nextValue);
                  onFocusField?.("transactionDate", nextValue);
                  setDatePopoverOpen(false);
                  onPreviewEvidence?.(null);
                }}
                onFocus={() => {
                  setMerchantOpen(false);
                  setMerchantHiIndex(-1);
                  setDatePopoverOpen(dateCandidates.length > 1);
                  onFocusField?.("transactionDate", transactionDate);
                }}
                controlClassName={`h-[50px] min-w-0 text-base ${fieldErrors.transactionDate ? invalidFieldClass : ""}`}
              />
              {showDatePopover && (
                <div
                  role="listbox"
                  aria-label={t("receiptOcr.review.dateCandidates")}
                  className="absolute inset-x-0 top-[54px] z-30 rounded-2xl border border-[var(--color-border-default)] bg-[var(--color-surface-default)] py-1.5 shadow-[0_12px_32px_rgba(17,19,18,0.14),0_2px_8px_rgba(17,19,18,0.06)]"
                >
                  {dateCandidates.map((cand) => {
                    const isSelected = transactionDate === cand.isoDate;
                    return (
                      <button
                        key={`${cand.evidence.id}-${cand.isoDate}`}
                        type="button"
                        role="option"
                        aria-selected={isSelected}
                        onMouseEnter={() => onPreviewEvidence?.(cand.evidence)}
                        onMouseLeave={() => onPreviewEvidence?.(null)}
                        onMouseDown={(e) => {
                          e.preventDefault();
                          handleFieldChange("transactionDate", cand.isoDate);
                          onFocusField?.("transactionDate", cand.isoDate);
                          setDatePopoverOpen(false);
                          onPreviewEvidence?.(null);
                        }}
                        className="flex min-h-[42px] w-full items-center gap-2.5 px-3.5 py-2 text-left text-sm transition-colors hover:bg-[var(--color-surface-muted)]"
                      >
                        <Calendar
                          aria-hidden="true"
                          className="size-4 shrink-0 text-[var(--color-text-muted)]"
                        />
                        <span className="min-w-0 flex-1 truncate">
                          <span className="font-medium text-[var(--color-text-strong)]">{cand.isoDate}</span>{" "}
                          <span className="text-xs text-[var(--color-text-muted)]">— {cand.displayText}</span>
                        </span>
                        {isSelected && (
                          <Check
                            aria-hidden="true"
                            className="size-4 shrink-0 text-[var(--color-primary-800)]"
                          />
                        )}
                      </button>
                    );
                  })}
                </div>
              )}
            </div>
          </div>

          {/* Total Amount */}
          <div>
            <div className="mb-1 flex min-h-11 min-w-0 items-center justify-start gap-2 lg:min-h-9">
              <label
                htmlFor="field-totalAmount"
                className="text-sm font-medium text-[var(--color-text-primary)]"
              >
                {t("receiptOcr.detail.fields.total")}
              </label>
              {onShowEvidence && draft.evidence?.some((item) => item.fieldPath === "totalAmount") && (
                <Button
                  type="button"
                  size="sm"
                  variant="ghost"
                  disabled={isSubmitting}
                  className="h-11 w-11 !px-0 !text-[var(--color-primary-800)] lg:h-9 lg:w-9"
                  aria-label={t("receiptOcr.review.evidence")}
                  title={t("receiptOcr.review.evidence")}
                  onClick={() => onShowEvidence("totalAmount")}
                >
                  <ScanSearch aria-hidden="true" className="size-4" />
                </Button>
              )}
            </div>
            <TextField
              id="field-totalAmount"
              error={inlineFieldError(fieldErrors.totalAmount)}
              aria-required="true"
              inputMode="decimal"
              type="text"
              value={totalAmount}
              disabled={isSubmitting}
              onChange={(e) => handleFieldChange("totalAmount", e.target.value)}
              onFocus={() => onFocusField?.("totalAmount")}
              placeholder="0"
              controlClassName={`h-[50px] min-w-0 text-base ${fieldErrors.totalAmount ? invalidFieldClass : ""}`}
            />
          </div>

          {/* Currency */}
          <div>
            <div className="mb-1 flex min-h-11 min-w-0 items-center justify-between gap-2 lg:min-h-9">
              <label
                htmlFor="field-currency"
                className="text-sm font-medium text-[var(--color-text-primary)]"
              >
                {t("receiptOcr.detail.fields.currency")}
              </label>
            </div>
            <SelectField
              id="field-currency"
              error={inlineFieldError(fieldErrors.currency)}
              aria-required="true"
              value={currency}
              disabled={isSubmitting}
              onChange={(e) => handleFieldChange("currency", e.target.value)}
              onFocus={() => onFocusField?.("currency")}
              controlClassName={`h-[50px] min-w-0 text-base ${fieldErrors.currency ? invalidFieldClass : ""}`}
            >
              <option value="">{t("receiptOcr.review.selectCurrency")}</option>
              <option value="JPY">JPY (¥)</option>
              <option value="VND">VND (₫)</option>
              <option value="USD">USD ($)</option>
            </SelectField>
          </div>

          {/* Account Selection */}
          <div>
            <div className="mb-1 flex min-h-11 min-w-0 items-center justify-between gap-2 lg:min-h-9">
              <label
                htmlFor="field-accountId"
                className="text-sm font-medium text-[var(--color-text-primary)]"
              >
                {t("receiptOcr.detail.confirm.account")}
              </label>
              {recentAccount?.id === accountId && (
                <span className="text-right text-[10px] px-1.5 py-0.5 rounded bg-[var(--color-surface-subtle)] text-[var(--color-text-muted)] border border-[var(--color-border-subtle)]">
                  {t("receiptOcr.review.recent")}
                </span>
              )}
            </div>
            <SelectField
              id="field-accountId"
              error={inlineFieldError(fieldErrors.accountId)}
              aria-required="true"
              value={accountId}
              disabled={isSubmitting}
              onChange={(e) => handleFieldChange("accountId", e.target.value)}
              controlClassName={`h-[50px] min-w-0 text-base ${fieldErrors.accountId ? invalidFieldClass : ""}`}
            >
              <option value="">{t("receiptOcr.detail.confirm.selectAccount")}</option>
              {accounts.map((acc) => (
                <option key={acc.id} value={acc.id}>
                  {acc.name} ({acc.currency})
                </option>
              ))}
            </SelectField>
          </div>

          {/* Category Selection */}
          <div>
            <div className="mb-1 flex min-h-11 min-w-0 items-center justify-between gap-2 lg:min-h-9">
              <label
                htmlFor="field-categoryId"
                className="text-sm font-medium text-[var(--color-text-primary)]"
              >
                {t("receiptOcr.detail.fields.category")}
              </label>
            </div>
            <SelectField
              id="field-categoryId"
              value={categoryId}
              disabled={isSubmitting}
              onChange={(e) => handleFieldChange("categoryId", e.target.value)}
              controlClassName="h-[50px] min-w-0 text-base"
            >
              <option value="">{t("receiptOcr.review.selectCategory")}</option>
              {categories.map((cat) => (
                <option key={cat.id} value={cat.id}>
                  {cat.name}
                </option>
              ))}
            </SelectField>
          </div>

          {/* Note */}
          <div className="@min-[28rem]:col-span-2">
            <label
              htmlFor="field-note"
              className="block text-sm font-medium text-[var(--color-text-primary)] mb-1"
            >
              {t("receiptOcr.review.note")}
            </label>
            <TextField
              id="field-note"
              type="text"
              value={note}
              disabled={isSubmitting}
              onChange={(e) => handleFieldChange("note", e.target.value)}
              placeholder={t("receiptOcr.review.noteHint")}
              controlClassName="h-[50px] min-w-0 text-base"
            />
          </div>
        </div>

        {/* Items accordion */}
        {items.length > 0 && (
          <div className="border border-[var(--color-border-subtle)] rounded-lg overflow-hidden">
            <Button
              type="button"
              onClick={() => setShowItems(!showItems)}
              variant="secondary"
              size="sm"
              className="max-w-full !whitespace-normal"
            >
              <span>{t("receiptOcr.review.items", { count: items.length })}</span>
              <span>{showItems ? "▲" : "▼"}</span>
            </Button>
            {showItems && (
              <div className="p-3 divide-y divide-[var(--color-border-subtle)] space-y-2">
                {items.map((it, idx) => (
                  <div key={idx} className="pt-2 first:pt-0 flex items-center justify-between text-xs">
                    <div className="truncate mr-2">
                      <span className="font-medium text-[var(--color-text-primary)]">{it.label}</span>
                      {it.quantity && (
                        <span className="text-[var(--color-text-muted)] ml-1.5">x{it.quantity}</span>
                      )}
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
        <div className="receipt-review-actions flex flex-wrap items-center justify-end gap-2 border-t border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] py-3 lg:pb-0">
          <Button
            type="button"
            onClick={handleDeferClick}
            disabled={isSubmitting}
            variant="secondary"
            size="lg"
          >
            {t("receiptOcr.review.later")}
          </Button>
          <Button
            type="button"
            onClick={handleConfirmClick}
            disabled={isSubmitting}
            size="lg"
            loading={isSubmitting}
            loadingLabel={t("receiptOcr.review.posting")}
          >
            {t("receiptOcr.review.post")}
          </Button>
        </div>
      </div>
    );
  },
);
