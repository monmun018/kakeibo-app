"use client";

import { DialogShell } from "../../components/ui/dialog-shell";
import { Dialog } from "@headlessui/react";
import { Button } from "../../components/ui/button";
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
    <DialogShell open dismissible={!busy} onClose={onCancel} panelClassName="p-6">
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
    </DialogShell>
  );
}
