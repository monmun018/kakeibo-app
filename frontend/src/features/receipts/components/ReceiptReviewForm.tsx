"use client";

import { CircleAlert, ScanSearch } from "lucide-react";

import React, {
  useState,
  useId,
  useRef,
  useImperativeHandle,
  forwardRef,
  useCallback,
  useSyncExternalStore,
} from "react";
import { matchesMerchantEvidence } from "../evidence";
import type { ReceiptDraft, ReceiptSnapshot, ReceiptDraftItem } from "../model";
import { useReceiptAutosave, AutosaveStatus } from "../hooks/useReceiptAutosave";
import { Button } from "../../../components/ui/button";
import { TextField, SelectField } from "../../../components/ui/field";
import { presentApiError } from "../../../lib/api-error";
import { useOptionalI18n } from "../../../components/i18n-provider";

function FieldErrorInfo({ message, align = "start" }: { message?: string; align?: "start" | "end" }) {
  const id = useId();
  const [open, setOpen] = useState(false);
  if (!message) return null;
  return (
    <span
      className="relative inline-flex shrink-0"
      onMouseEnter={() => setOpen(true)}
      onMouseLeave={() => setOpen(false)}
    >
      <button
        type="button"
        className="inline-flex size-11 items-center justify-center rounded-xl text-[var(--color-error-700)] focus-visible:outline-none focus-visible:ring-4 focus-visible:ring-[rgba(233,103,103,0.2)] lg:size-9"
        aria-label={message}
        aria-describedby={open ? id : undefined}
        aria-expanded={open}
        onFocus={() => setOpen(true)}
        onBlur={() => setOpen(false)}
        onClick={() => setOpen(true)}
        onKeyDown={(event) => {
          if (event.key === "Escape") setOpen(false);
        }}
      >
        <CircleAlert aria-hidden="true" className="size-4" />
      </button>
      {open && (
        <span
          id={id}
          role="tooltip"
          className={`absolute top-full z-30 w-max max-w-[min(15rem,70vw)] rounded-lg border border-[var(--color-error-200)] bg-[var(--color-surface-default)] px-3 py-2 text-xs font-medium text-[var(--color-error-800)] shadow-lg ${align === "end" ? "right-0" : "left-0"}`}
        >
          {message}
        </span>
      )}
    </span>
  );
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
  activeField?: string | null;
}

export interface ReceiptReviewFormHandle {
  safeLeave: () => Promise<boolean>;
  isDirty: () => boolean;
}

export const ReceiptReviewForm = forwardRef<ReceiptReviewFormHandle, ReceiptReviewFormProps>(
  function ReceiptReviewForm(
    { draft, accounts, categories, onSaveDraft, onConfirm, onDefer, onFocusField, onShowEvidence },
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
          {/* Merchant Name */}
          <div className="@min-[28rem]:col-span-2">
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
            <TextField
              id="field-merchantName"
              type="text"
              value={merchantName}
              disabled={isSubmitting}
              onChange={(e) => handleFieldChange("merchantName", e.target.value)}
              onFocus={() => onFocusField?.("merchantName", merchantName)}
              placeholder={t("receiptOcr.review.merchant")}
              controlClassName="h-[50px] min-w-0 text-base"
            />
          </div>

          {/* Transaction Date */}
          <div className="@min-[28rem]:col-span-2">
            <div className="mb-1 flex min-h-11 min-w-0 items-center justify-start gap-2 lg:min-h-9">
              <label
                htmlFor="field-transactionDate"
                className="text-sm font-medium text-[var(--color-text-primary)]"
              >
                {t("receiptOcr.detail.fields.date")}
              </label>
              <FieldErrorInfo message={fieldErrors.transactionDate} />
              {onShowEvidence && draft.evidence?.some((item) => item.fieldPath === "transactionDate") && (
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
            <TextField
              id="field-transactionDate"
              error={fieldErrors.transactionDate}
              errorClassName="sr-only"
              aria-required="true"
              type="date"
              value={transactionDate}
              disabled={isSubmitting}
              onChange={(e) => handleFieldChange("transactionDate", e.target.value)}
              onFocus={() => onFocusField?.("transactionDate")}
              controlClassName={`h-[50px] min-w-0 text-base ${fieldErrors.transactionDate ? invalidFieldClass : ""}`}
            />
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
              <FieldErrorInfo message={fieldErrors.totalAmount} />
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
              error={fieldErrors.totalAmount}
              errorClassName="sr-only"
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
              <FieldErrorInfo message={fieldErrors.currency} align="end" />
            </div>
            <SelectField
              id="field-currency"
              error={fieldErrors.currency}
              errorClassName="sr-only"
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
              <FieldErrorInfo message={fieldErrors.accountId} align="end" />
              {recentAccount?.id === accountId && (
                <span className="text-right text-[10px] px-1.5 py-0.5 rounded bg-[var(--color-surface-subtle)] text-[var(--color-text-muted)] border border-[var(--color-border-subtle)]">
                  {t("receiptOcr.review.recent")}
                </span>
              )}
            </div>
            <SelectField
              id="field-accountId"
              error={fieldErrors.accountId}
              errorClassName="sr-only"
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
