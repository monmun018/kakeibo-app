"use client";

import { Dialog } from "@headlessui/react";
import { useMemo, useState } from "react";
import { Button } from "../../components/button";
import { useI18n } from "../../components/i18n-provider";
import type { MailImportAccount, MailImportCategory } from "./mail-import-types";

/**
 * Modal dialog presented before bulk confirming candidates, allowing the user to select
 * a target JPY account and optional category for unassigned candidates.
 */
export function MailCandidateConfirmDialog({
  selectedCount,
  totalAmount,
  hasMissingAccount,
  accounts,
  categories,
  busy,
  onCancel,
  onConfirm,
}: {
  selectedCount: number;
  totalAmount: number;
  hasMissingAccount: boolean;
  accounts: MailImportAccount[];
  categories: MailImportCategory[];
  busy: boolean;
  onCancel: () => void;
  onConfirm: (options: { accountId?: string; categoryId?: string | null }) => void;
}) {
  const { t } = useI18n();
  const jpyAccounts = useMemo(
    () => accounts.filter((account) => account.currency === "JPY"),
    [accounts],
  );

  // Pre-select the first JPY account by default only when some candidate has missing account
  const [selectedAccountId, setSelectedAccountId] = useState<string>(
    () => (hasMissingAccount && jpyAccounts.length > 0 ? jpyAccounts[0].id : ""),
  );
  const [selectedCategoryId, setSelectedCategoryId] = useState<string>("");

  const handleSubmit = (event: React.FormEvent) => {
    event.preventDefault();
    onConfirm({
      accountId: selectedAccountId || undefined,
      categoryId: selectedCategoryId || undefined,
    });
  };

  const isConfirmDisabled = hasMissingAccount && !selectedAccountId;

  return (
    <Dialog open onClose={onCancel} className="relative z-50">
      <div
        className="fixed inset-0 bg-[color-mix(in_oklab,var(--color-neutral-900)_40%,transparent)]"
        aria-hidden="true"
      />
      <div className="fixed inset-0 flex items-center justify-center p-4">
        <Dialog.Panel className="w-full max-w-md rounded-[18px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] p-6 shadow-xl">
          <Dialog.Title className="text-[18px] font-extrabold tracking-[var(--tracking-medium)] text-[var(--color-text-strong)]">
            {t("mailImportConfirm.title", { count: selectedCount })}
          </Dialog.Title>
          <Dialog.Description className="mt-2 text-[14px] text-[var(--color-text-muted)]">
            {t("mailImportConfirm.description", {
              count: selectedCount,
              amount: totalAmount.toLocaleString(),
            })}
          </Dialog.Description>

          <form onSubmit={handleSubmit} className="mt-4 space-y-4">
            <div>
              <label
                htmlFor="bulk-confirm-account"
                className="block text-[14px] font-medium text-[var(--color-text-strong)]"
              >
                {t("mailImportConfirm.accountLabel")}
                {hasMissingAccount ? (
                  <span className="ml-1 text-[var(--color-error-600)]">*</span>
                ) : null}
              </label>
              <select
                id="bulk-confirm-account"
                aria-label={t("mailImportConfirm.accountLabel")}
                value={selectedAccountId}
                onChange={(event) => setSelectedAccountId(event.target.value)}
                className="mt-1.5 h-11 w-full rounded-[12px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 text-[14px] text-[var(--color-text-strong)]"
              >
                {!hasMissingAccount ? (
                  <option value="">{t("mailImportConfirm.keepExistingAccount")}</option>
                ) : (
                  <option value="" disabled>
                    {t("mailImportConfirm.selectAccountPlaceholder")}
                  </option>
                )}
                {jpyAccounts.map((account) => (
                  <option key={account.id} value={account.id}>
                    {account.name} ({account.currency})
                  </option>
                ))}
              </select>
              {hasMissingAccount && !selectedAccountId ? (
                <p role="alert" className="mt-1 text-[13px] text-[var(--color-error-600)]">
                  {t("mailImport.errors.accountJpyRequired")}
                </p>
              ) : null}
            </div>

            <div>
              <label
                htmlFor="bulk-confirm-category"
                className="block text-[14px] font-medium text-[var(--color-text-strong)]"
              >
                {t("mailImportConfirm.categoryLabel")}
              </label>
              <select
                id="bulk-confirm-category"
                aria-label={t("mailImportConfirm.categoryLabel")}
                value={selectedCategoryId}
                onChange={(event) => setSelectedCategoryId(event.target.value)}
                className="mt-1.5 h-11 w-full rounded-[12px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 text-[14px] text-[var(--color-text-strong)]"
              >
                <option value="">{t("mailImportConfirm.keepOrUncategorized")}</option>
                {categories.map((category) => (
                  <option key={category.id} value={category.id}>
                    {category.name}
                  </option>
                ))}
              </select>
            </div>

            <div className="mt-6 flex justify-end gap-2">
              <Button type="button" variant="secondary" onClick={onCancel} disabled={busy}>
                {t("common.cancel")}
              </Button>
              <Button
                type="submit"
                loading={busy}
                disabled={busy || isConfirmDisabled}
              >
                {t("mailImportConfirm.confirmAction")}
              </Button>
            </div>
          </form>
        </Dialog.Panel>
      </div>
    </Dialog>
  );
}
