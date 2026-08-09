"use client";

import { useCallback, useEffect, useState } from "react";
import { Button } from "../../components/button";
import { useI18n } from "../../components/i18n-provider";
import { useNotification } from "../../components/notification-provider";
import { ErrorState, LoadingState } from "../../components/ui/empty-state";
import { Surface } from "../../components/ui/surface";
import { MailCandidateDiscardDialog } from "./MailCandidateDiscardDialog";
import {
  candidateAction,
  getCandidate,
  listAccounts,
  listExpenseCategories,
  mailImportErrorMessage,
  patchCandidate,
} from "./api";
import type { MailCandidate, MailImportAccount, MailImportCategory } from "./mail-import-types";

export function MailCandidateDetail({ candidateId }: { candidateId: string }) {
  const { t } = useI18n();
  const notification = useNotification();
  const [candidate, setCandidate] = useState<MailCandidate | null>(null);
  const [accounts, setAccounts] = useState<MailImportAccount[]>([]);
  const [categories, setCategories] = useState<MailImportCategory[]>([]);
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  const [discardPending, setDiscardPending] = useState(false);
  const load = useCallback(async () => {
    setError("");
    try {
      const [nextCandidate, nextAccounts, nextCategories] = await Promise.all([
        getCandidate(candidateId),
        listAccounts(),
        listExpenseCategories(),
      ]);
      setCandidate(nextCandidate);
      setAccounts(nextAccounts);
      setCategories(nextCategories);
    } catch (reason) {
      setError(mailImportErrorMessage(reason, t, "mailImport.errors.candidate"));
    }
  }, [candidateId, t]);
  useEffect(() => {
    void load();
  }, [load]);
  const update = <K extends keyof MailCandidate>(key: K, value: MailCandidate[K]) =>
    setCandidate((current) => (current ? { ...current, [key]: value } : current));
  const valid = () => {
    if (!candidate || !Number.isFinite(candidate.amount) || candidate.amount <= 0) {
      setError(t("mailImport.errors.amountInvalid"));
      return false;
    }
    const account = accounts.find((item) => item.id === candidate.accountId);
    if (!account || account.currency !== "JPY") {
      setError(t("mailImport.errors.accountJpyRequired"));
      return false;
    }
    if (candidate.categoryId && !categories.some((item) => item.id === candidate.categoryId)) {
      setError(t("mailImport.errors.expenseCategoryRequired"));
      return false;
    }
    return true;
  };
  const save = async () => {
    if (!candidate || !valid()) return;
    setBusy(true);
    setError("");
    try {
      const action = await patchCandidate(candidate.id, {
        expectedVersion: candidate.version,
        amount: candidate.amount,
        transactionDate: candidate.transactionDate,
        merchant: candidate.merchant,
        accountId: candidate.accountId,
        categoryId: candidate.categoryId,
        note: candidate.note,
      });
      setCandidate({ ...candidate, version: action.version, status: action.status });
      notification.success(t("mailImport.detail.saved"));
    } catch (reason) {
      setError(mailImportErrorMessage(reason, t, "mailImport.errors.candidate"));
    } finally {
      setBusy(false);
    }
  };
  const act = async (action: "confirm" | "defer" | "discard" | "reopen") => {
    if (!candidate || (action === "confirm" && !valid())) return;
    setBusy(true);
    setError("");
    try {
      const result = await candidateAction(candidate.id, action, candidate.version);
      setCandidate({ ...candidate, status: result.status, version: result.version });
      notification.success(t("mailImport.detail.actionSaved"));
    } catch (reason) {
      setError(mailImportErrorMessage(reason, t, "mailImport.errors.candidate"));
    } finally {
      setBusy(false);
    }
  };
  if (!candidate && !error) return <LoadingState label={t("mailImport.detail.loading")} />;
  if (!candidate)
    return (
      <ErrorState title={error} action={<Button onClick={() => void load()}>{t("common.refresh")}</Button>} />
    );
  const jpyAccounts = accounts.filter((account) => account.currency === "JPY");
  return (
    <>
      <Surface padding="lg">
        <h1 className="headline-md text-[var(--color-text-strong)]">{t("mailImport.detail.title")}</h1>
        {error ? (
          <p role="alert" className="body-sm mt-3 text-[var(--color-error-800)]">
            {error}
          </p>
        ) : null}
        <div className="mt-5 grid gap-4 md:grid-cols-2">
          <label className="body-sm text-[var(--color-text-muted)]">
            {t("mailImport.detail.amount")}
            <input
              aria-label={t("mailImport.detail.amount")}
              type="number"
              min="0.01"
              value={candidate.amount}
              onChange={(event) => update("amount", Number(event.target.value))}
              className="mt-2 h-11 w-full rounded-[12px] border border-[var(--color-border-default)] px-3 text-[var(--color-text-strong)]"
            />
          </label>
          <label className="body-sm text-[var(--color-text-muted)]">
            {t("mailImport.detail.date")}
            <input
              aria-label={t("mailImport.detail.date")}
              type="date"
              value={candidate.transactionDate}
              onChange={(event) => update("transactionDate", event.target.value)}
              className="mt-2 h-11 w-full rounded-[12px] border border-[var(--color-border-default)] px-3 text-[var(--color-text-strong)]"
            />
          </label>
          <label className="body-sm text-[var(--color-text-muted)]">
            {t("mailImport.detail.merchant")}
            <input
              aria-label={t("mailImport.detail.merchant")}
              value={candidate.merchant}
              onChange={(event) => update("merchant", event.target.value)}
              className="mt-2 h-11 w-full rounded-[12px] border border-[var(--color-border-default)] px-3 text-[var(--color-text-strong)]"
            />
          </label>
          <label className="body-sm text-[var(--color-text-muted)]">
            {t("mailImport.detail.account")}
            <select
              aria-label={t("mailImport.detail.account")}
              value={candidate.accountId}
              onChange={(event) => update("accountId", event.target.value)}
              className="mt-2 h-11 w-full rounded-[12px] border border-[var(--color-border-default)] px-3 text-[var(--color-text-strong)]"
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
              value={candidate.categoryId || ""}
              onChange={(event) => update("categoryId", event.target.value || null)}
              className="mt-2 h-11 w-full rounded-[12px] border border-[var(--color-border-default)] px-3 text-[var(--color-text-strong)]"
            >
              <option value="">{t("common.none")}</option>
              {categories.map((category) => (
                <option key={category.id} value={category.id}>
                  {category.name}
                </option>
              ))}
            </select>
          </label>
          <label className="body-sm text-[var(--color-text-muted)]">
            {t("mailImport.detail.note")}
            <input
              aria-label={t("mailImport.detail.note")}
              value={candidate.note || ""}
              onChange={(event) => update("note", event.target.value || null)}
              className="mt-2 h-11 w-full rounded-[12px] border border-[var(--color-border-default)] px-3 text-[var(--color-text-strong)]"
            />
          </label>
        </div>
        <div className="mt-5 flex flex-wrap gap-2">
          <Button loading={busy} onClick={() => void save()}>
            {t("common.saveChanges")}
          </Button>
          {candidate.status === "PENDING_REVIEW" || candidate.status === "DEFERRED" ? (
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
          ) : candidate.status === "DISCARDED" ? (
            <Button variant="secondary" loading={busy} onClick={() => void act("reopen")}>
              {t("mailImport.detail.reopen")}
            </Button>
          ) : null}
        </div>
      </Surface>
      {discardPending ? (
        <MailCandidateDiscardDialog
          title={t("mailImportDiscard.detailTitle")}
          description={t("mailImportDiscard.detailDescription", { merchant: candidate.merchant })}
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
