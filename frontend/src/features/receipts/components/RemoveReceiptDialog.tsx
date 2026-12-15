"use client";

import { Dialog } from "@headlessui/react";
import { useI18n } from "../../../components/i18n-provider";
import { Button } from "../../../components/ui/button";

export function RemoveReceiptDialog({
  count,
  busy,
  onClose,
  onConfirm,
}: {
  count: number;
  busy: boolean;
  onClose: () => void;
  onConfirm: () => void;
}) {
  const { t } = useI18n();
  return (
    <Dialog
      open
      onClose={() => {
        if (!busy) onClose();
      }}
      className="fixed inset-0 z-50"
    >
      <div aria-hidden="true" className="fixed inset-0 bg-black/40" />
      <div className="fixed inset-0 flex items-end justify-center p-4 sm:items-center">
        <Dialog.Panel className="w-full max-w-md rounded-2xl bg-[var(--color-surface-default)] p-5 shadow-xl">
          <Dialog.Title className="text-lg font-semibold">
            {t("receiptOcr.list.bulkRemoveTitle")}
          </Dialog.Title>
          <Dialog.Description className="mt-2 break-words text-sm text-[var(--color-text-muted)]">
            {t("receiptOcr.list.bulkRemoveDescription", { count })}
          </Dialog.Description>
          <div className="mt-5 flex flex-wrap justify-end gap-2">
            <Button type="button" size="lg" variant="secondary" onClick={onClose} disabled={busy}>
              {t("common.cancel")}
            </Button>
            <Button type="button" size="lg" variant="danger" onClick={onConfirm} loading={busy}>
              {t("receiptOcr.list.removeConfirm")}
            </Button>
          </div>
        </Dialog.Panel>
      </div>
    </Dialog>
  );
}
