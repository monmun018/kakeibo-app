"use client";

import { Dialog, Transition } from "@headlessui/react";
import { X } from "lucide-react";
import { Fragment, useState } from "react";
import { Button } from "../../components/button";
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
  onActionSuccess?: (action: "confirm" | "defer" | "discard" | "reopen", result: CandidateActionResponse) => void;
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
  const [busy, setBusy] = useState(false);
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
    setBusy(true);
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
      setBusy(false);
    }
  };

  const act = async (action: "confirm" | "defer" | "discard" | "reopen") => {
    if (action === "confirm" && !valid()) return;
    setBusy(true);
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
      setBusy(false);
    }
  };

  const jpyAccounts = accounts.filter((account) => account.currency === "JPY");

  return (
    <>
      <Transition show={open} as={Fragment}>
        <Dialog onClose={onClose} className="relative z-50">
          <Transition.Child
            as={Fragment}
            enter="transition-opacity ease-out duration-200"
            enterFrom="opacity-0"
            enterTo="opacity-100"
            leave="transition-opacity ease-in duration-150"
            leaveFrom="opacity-100"
            leaveTo="opacity-0"
          >
            <div
              className="fixed inset-0 bg-[color-mix(in_oklab,var(--color-neutral-900)_40%,transparent)]"
              aria-hidden="true"
            />
          </Transition.Child>

          <div className="fixed inset-0 overflow-y-auto">
            <div className="flex min-h-full items-center justify-center p-4">
              <Transition.Child
                as={Fragment}
                enter="transition ease-out duration-200 transform"
                enterFrom="opacity-0 scale-95"
                enterTo="opacity-100 scale-100"
                leave="transition ease-in duration-150 transform"
                leaveFrom="opacity-100 scale-100"
                leaveTo="opacity-0 scale-95"
              >
                <Dialog.Panel className="w-full max-w-lg max-h-[min(90dvh,640px)] flex flex-col rounded-[18px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] shadow-xl overflow-hidden">
                  {/* Header */}
                  <div className="flex items-center justify-between border-b border-[var(--color-border-subtle)] px-6 py-4 shrink-0">
                    <Dialog.Title className="headline-sm text-[var(--color-text-strong)] text-[16px]">
                      {t("mailImport.detail.title")}
                    </Dialog.Title>
                    <button
                      type="button"
                      onClick={onClose}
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
                        <input
                          aria-label={t("mailImport.detail.amount")}
                          type="number"
                          min="0.01"
                          value={formState.amount}
                          onChange={(event) => update("amount", Number(event.target.value))}
                          className="mt-1.5 h-11 w-full rounded-[12px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 text-[var(--color-text-strong)] focus:outline-none focus:ring-1 focus:ring-[var(--color-primary-500)]"
                        />
                      </label>

                      <label className="body-sm text-[var(--color-text-muted)]">
                        {t("mailImport.detail.date")}
                        <input
                          aria-label={t("mailImport.detail.date")}
                          type="date"
                          value={formState.transactionDate}
                          onChange={(event) => update("transactionDate", event.target.value)}
                          className="mt-1.5 h-11 w-full rounded-[12px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 text-[var(--color-text-strong)] focus:outline-none focus:ring-1 focus:ring-[var(--color-primary-500)]"
                        />
                      </label>
                    </div>

                    <label className="body-sm block text-[var(--color-text-muted)]">
                      {t("mailImport.detail.merchant")}
                      <input
                        aria-label={t("mailImport.detail.merchant")}
                        value={formState.merchant}
                        onChange={(event) => update("merchant", event.target.value)}
                        className="mt-1.5 h-11 w-full rounded-[12px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 text-[var(--color-text-strong)] focus:outline-none focus:ring-1 focus:ring-[var(--color-primary-500)]"
                      />
                    </label>

                    <div className="grid gap-4 sm:grid-cols-2">
                      <label className="body-sm text-[var(--color-text-muted)]">
                        {t("mailImport.detail.account")}
                        <select
                          aria-label={t("mailImport.detail.account")}
                          value={formState.accountId || ""}
                          onChange={(event) => update("accountId", event.target.value)}
                          className="mt-1.5 h-11 w-full rounded-[12px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 text-[var(--color-text-strong)] focus:outline-none focus:ring-1 focus:ring-[var(--color-primary-500)]"
                        >
                          <option value="">{t("mailImport.detail.chooseAccount")}</option>
                          {jpyAccounts.map((account) => (
                            <option key={account.id} value={account.id}>
                              {account.name}
                            </option>
                          ))}
                        </select>
                      </label>

                      <label className="body-sm text-[var(--color-text-muted)]">
                        {t("mailImport.detail.category")}
                        <select
                          aria-label={t("mailImport.detail.category")}
                          value={formState.categoryId || ""}
                          onChange={(event) => update("categoryId", event.target.value || null)}
                          className="mt-1.5 h-11 w-full rounded-[12px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 text-[var(--color-text-strong)] focus:outline-none focus:ring-1 focus:ring-[var(--color-primary-500)]"
                        >
                          <option value="">{t("common.none")}</option>
                          {categories.map((category) => (
                            <option key={category.id} value={category.id}>
                              {category.name}
                            </option>
                          ))}
                        </select>
                      </label>
                    </div>

                    <label className="body-sm block text-[var(--color-text-muted)]">
                      {t("mailImport.detail.note")}
                      <input
                        aria-label={t("mailImport.detail.note")}
                        value={formState.note || ""}
                        onChange={(event) => update("note", event.target.value || null)}
                        className="mt-1.5 h-11 w-full rounded-[12px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 text-[var(--color-text-strong)] focus:outline-none focus:ring-1 focus:ring-[var(--color-primary-500)]"
                      />
                    </label>

                  </div>

                  {/* Footer Actions */}
                  <div className="border-t border-[var(--color-border-subtle)] px-6 py-3.5 bg-[var(--color-surface-muted)] flex flex-wrap items-center justify-between gap-2 shrink-0">
                    <Button variant="secondary" onClick={onClose} disabled={busy}>
                      {t("common.cancel")}
                    </Button>
                    <div className="flex flex-wrap gap-2">
                      <Button variant="secondary" loading={busy} onClick={() => void save()}>
                        {t("common.saveChanges")}
                      </Button>
                      {formState.status === "PENDING_REVIEW" || formState.status === "DEFERRED" ? (
                        <>
                          <Button loading={busy} onClick={() => void act("confirm")}>
                            {t("mailImport.detail.confirm")}
                          </Button>
                          <Button variant="secondary" loading={busy} onClick={() => void act("defer")}>
                            {t("mailImport.detail.defer")}
                          </Button>
                          <Button variant="secondary" loading={busy} onClick={() => setDiscardPending(true)}>
                            {t("mailImport.detail.discard")}
                          </Button>
                        </>
                      ) : formState.status === "DISCARDED" ? (
                        <Button variant="secondary" loading={busy} onClick={() => void act("reopen")}>
                          {t("mailImport.detail.reopen")}
                        </Button>
                      ) : null}
                    </div>
                  </div>
                </Dialog.Panel>
              </Transition.Child>
            </div>
          </div>
        </Dialog>
      </Transition>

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
