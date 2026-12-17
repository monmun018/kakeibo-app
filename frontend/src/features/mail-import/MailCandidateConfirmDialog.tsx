"use client";

import { Dialog } from "@headlessui/react";
import { Button } from "../../components/button";
import { useI18n } from "../../components/i18n-provider";

/**
 * Confirmation modal presented before bulk confirming validated candidates using each row's
 * already-selected JPY account and expense category.
 */
export function MailCandidateConfirmDialog({
  selectedCount,
  totalAmount,
  busy,
  onCancel,
  onConfirm,
}: {
  selectedCount: number;
  totalAmount: number;
  busy: boolean;
  onCancel: () => void;
  onConfirm: () => void;
}) {
  const { t } = useI18n();

  const handleSubmit = (event: React.FormEvent) => {
    event.preventDefault();
    onConfirm();
  };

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

          <form onSubmit={handleSubmit} className="mt-6 flex justify-end gap-2">
            <Button type="button" variant="secondary" onClick={onCancel} disabled={busy}>
              {t("common.cancel")}
            </Button>
            <Button type="submit" loading={busy} disabled={busy}>
              {t("mailImportConfirm.confirmAction")}
            </Button>
          </form>
        </Dialog.Panel>
      </div>
    </Dialog>
  );
}
