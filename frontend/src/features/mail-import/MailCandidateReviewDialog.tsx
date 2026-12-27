"use client";

import { DialogShell } from "../../components/ui/dialog-shell";
import { Dialog } from "@headlessui/react";
import { X } from "lucide-react";
import { useState } from "react";
import { Button } from "../../components/ui/button";
import { SelectField, TextField } from "../../components/ui/field";
import { useI18n } from "../../components/i18n-provider";
import { useNotification } from "../../components/notification-provider";
import { MailCandidateDiscardDialog } from "./MailCandidateDiscardDialog";
import { candidateAction, mailImportErrorMessage, patchCandidate } from "./api";
import type {
  CandidateActionResponse,
  MailCandidate,
  MailImportAccount,
  MailImportCategory,
} from "./mail-import-types";

export interface MailCandidateReviewDialogProps {
  open: boolean;
  onClose: () => void;
  candidate: MailCandidate;
  accounts: MailImportAccount[];
  categories: MailImportCategory[];
  onSaved?: (candidate: MailCandidate) => void;
  onActionSuccess?: (
    action: "confirm" | "defer" | "discard" | "reopen",
    result: CandidateActionResponse,
  ) => void;
}

/**
 * Accessible modal dialog that allows editing and confirming, deferring, or discarding an email import candidate in-place.
 */
export function MailCandidateReviewDialog({
  open,
  onClose,
  candidate,
  accounts,
  categories,
  onSaved,
  onActionSuccess,
}: MailCandidateReviewDialogProps) {
  const { t } = useI18n();
  const notification = useNotification();
  const [formState, setFormState] = useState<MailCandidate>(candidate);
  const [error, setError] = useState("");
  const [pending, setPending] = useState<"save" | "confirm" | "defer" | "discard" | "reopen" | null>(null);
  const busy = pending !== null;
  // The queue handles late draft saves after navigation. Status changes must finish before dismissal.
  const dismissible = !busy || pending === "save";
  const [discardPending, setDiscardPending] = useState(false);

  const [prevSync, setPrevSync] = useState({ candidate, open });
  if (prevSync.candidate !== candidate || prevSync.open !== open) {
    setPrevSync({ candidate, open });
    setFormState(candidate);
    setError("");
  }

  const update = <K extends keyof MailCandidate>(key: K, value: MailCandidate[K]) =>
    setFormState((current) => ({ ...current, [key]: value }));

  const valid = () => {
    if (!Number.isFinite(formState.amount) || formState.amount <= 0) {
      setError(t("mailImport.errors.amountInvalid"));
      return false;
    }
    const account = accounts.find((item) => item.id === formState.accountId);
    if (!account || account.currency !== "JPY") {
      setError(t("mailImport.errors.accountJpyRequired"));
      return false;
    }
    if (formState.categoryId && !categories.some((item) => item.id === formState.categoryId)) {
      setError(t("mailImport.errors.expenseCategoryRequired"));
      return false;
    }
    return true;
  };

  const save = async () => {
    if (!valid()) return;
    setPending("save");
    setError("");
    try {
      const action = await patchCandidate(formState.id, {
        expectedVersion: formState.version,
        amount: formState.amount,
        transactionDate: formState.transactionDate,
        merchant: formState.merchant,
        accountId: formState.accountId!,
        categoryId: formState.categoryId,
        note: formState.note,
      });
      const nextCandidate: MailCandidate = {
        ...formState,
        version: action.version,
        status: action.status,
      };
      setFormState(nextCandidate);
      onSaved?.(nextCandidate);
      notification.success(t("mailImport.detail.saved"));
    } catch (reason) {
      setError(mailImportErrorMessage(reason, t, "mailImport.errors.candidate"));
    } finally {
      setPending(null);
    }
  };

  const act = async (action: "confirm" | "defer" | "discard" | "reopen") => {
    if (action === "confirm" && !valid()) return;
    setPending(action);
    setError("");
    try {
      const result =
        action === "confirm"
          ? await candidateAction(formState.id, "confirm", {
              expectedVersion: formState.version,
              amount: formState.amount,
              transactionDate: formState.transactionDate,
              merchant: formState.merchant,
              accountId: formState.accountId!,
              categoryId: formState.categoryId,
              note: formState.note,
            })
          : await candidateAction(formState.id, action, formState.version);
      notification.success(t("mailImport.detail.actionSaved"));
      onActionSuccess?.(action, result);
      onClose();
    } catch (reason) {
      setError(mailImportErrorMessage(reason, t, "mailImport.errors.candidate"));
    } finally {
      setPending(null);
    }
  };

  const jpyAccounts = accounts.filter((account) => account.currency === "JPY");

  return (
    <>
      <DialogShell
        open={open}
        onClose={onClose}
        dismissible={dismissible}
        panelClassName="max-w-lg max-h-[min(90dvh,640px)] flex flex-col overflow-hidden"
      >
        {/* Header */}
        <div className="flex items-center justify-between border-b border-[var(--color-border-subtle)] px-6 py-4 shrink-0">
          <Dialog.Title className="headline-sm text-[var(--color-text-strong)] text-[16px]">
            {t("mailImport.detail.title")}
          </Dialog.Title>
          <button
            type="button"
            onClick={onClose}
            disabled={!dismissible}
            className="rounded-[8px] p-1.5 text-[var(--color-text-muted)] hover:bg-[var(--color-surface-muted)] hover:text-[var(--color-text-strong)] transition-colors"
            aria-label={t("common.close")}
          >
            <X className="h-4 w-4" aria-hidden="true" />
          </button>
        </div>

        {/* Body Form */}
        <div className="flex-1 overflow-y-auto p-6 space-y-4">
          {error ? (
            <p
              role="alert"
              className="body-sm text-[var(--color-error-800)] bg-[var(--color-error-50)] p-3 rounded-[10px] border border-[var(--color-error-200)]"
            >
              {error}
            </p>
          ) : null}

          <div className="grid gap-4 sm:grid-cols-2">
            <label className="body-sm text-[var(--color-text-muted)]">
              {t("mailImport.detail.amount")}
              <TextField
                aria-label={t("mailImport.detail.amount")}
                type="number"
                min="0.01"
                value={formState.amount}
                onChange={(event) => update("amount", Number(event.target.value))}
                className="mt-1.5 h-11 py-2"
              />
            </label>

            <label className="body-sm text-[var(--color-text-muted)]">
              {t("mailImport.detail.date")}
              <TextField
                aria-label={t("mailImport.detail.date")}
                type="date"
                value={formState.transactionDate}
                onChange={(event) => update("transactionDate", event.target.value)}
                className="mt-1.5 h-11 py-2"
              />
            </label>
          </div>

          <label className="body-sm block text-[var(--color-text-muted)]">
            {t("mailImport.detail.merchant")}
            <TextField
              aria-label={t("mailImport.detail.merchant")}
              value={formState.merchant}
              onChange={(event) => update("merchant", event.target.value)}
              className="mt-1.5 h-11 py-2"
            />
          </label>

          <div className="grid gap-4 sm:grid-cols-2">
            <SelectField
              size="md"
              label={t("mailImport.detail.account")}
              labelClassName="body-sm font-medium text-[var(--color-text-muted)] normal-case tracking-normal"
              aria-label={t("mailImport.detail.account")}
              value={formState.accountId || ""}
              onChange={(event) => update("accountId", event.target.value)}
            >
              <option value="">{t("mailImport.detail.chooseAccount")}</option>
              {jpyAccounts.map((account) => (
                <option key={account.id} value={account.id}>
                  {account.name}
                </option>
              ))}
            </SelectField>

            <SelectField
              size="md"
              label={t("mailImport.detail.category")}
              labelClassName="body-sm font-medium text-[var(--color-text-muted)] normal-case tracking-normal"
              aria-label={t("mailImport.detail.category")}
              value={formState.categoryId || ""}
              onChange={(event) => update("categoryId", event.target.value || null)}
            >
              <option value="">{t("common.none")}</option>
              {categories.map((category) => (
                <option key={category.id} value={category.id}>
                  {category.name}
                </option>
              ))}
            </SelectField>
          </div>

          <label className="body-sm block text-[var(--color-text-muted)]">
            {t("mailImport.detail.note")}
            <TextField
              aria-label={t("mailImport.detail.note")}
              value={formState.note || ""}
              onChange={(event) => update("note", event.target.value || null)}
              className="mt-1.5 h-11 py-2"
            />
          </label>
        </div>

        {/* Footer Actions */}
        <div className="border-t border-[var(--color-border-subtle)] px-6 py-3.5 bg-[var(--color-surface-muted)] flex flex-wrap items-center justify-between gap-2 shrink-0">
          <Button variant="secondary" onClick={onClose} disabled={busy}>
            {t("common.cancel")}
          </Button>
          <div className="flex flex-wrap gap-2">
            <Button
              variant="secondary"
              disabled={busy}
              loading={pending === "save"}
              onClick={() => void save()}
            >
              {t("common.saveChanges")}
            </Button>
            {formState.status === "PENDING_REVIEW" || formState.status === "DEFERRED" ? (
              <>
                <Button disabled={busy} loading={pending === "confirm"} onClick={() => void act("confirm")}>
                  {t("mailImport.detail.confirm")}
                </Button>
                <Button
                  variant="secondary"
                  disabled={busy}
                  loading={pending === "defer"}
                  onClick={() => void act("defer")}
                >
                  {t("mailImport.detail.defer")}
                </Button>
                <Button
                  variant="secondary"
                  disabled={busy}
                  loading={pending === "discard"}
                  onClick={() => setDiscardPending(true)}
                >
                  {t("mailImport.detail.discard")}
                </Button>
              </>
            ) : formState.status === "DISCARDED" ? (
              <Button
                variant="secondary"
                disabled={busy}
                loading={pending === "reopen"}
                onClick={() => void act("reopen")}
              >
                {t("mailImport.detail.reopen")}
              </Button>
            ) : null}
          </div>
        </div>
      </DialogShell>

      {discardPending ? (
        <MailCandidateDiscardDialog
          title={t("mailImportDiscard.detailTitle")}
          description={t("mailImportDiscard.detailDescription", { merchant: formState.merchant })}
          cancelLabel={t("common.cancel")}
          confirmLabel={t("mailImportDiscard.confirm")}
          busy={busy}
          onCancel={() => setDiscardPending(false)}
          onConfirm={() => {
            setDiscardPending(false);
            void act("discard");
          }}
        />
      ) : null}
    </>
  );
}
