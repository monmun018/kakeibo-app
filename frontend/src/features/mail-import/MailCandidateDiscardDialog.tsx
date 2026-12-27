"use client";

import { DialogShell } from "../../components/ui/dialog-shell";
import { Dialog } from "@headlessui/react";
import { Button } from "../../components/ui/button";

/** Presents the explicit confirmation required before candidates are permanently discarded. */
export function MailCandidateDiscardDialog({
  title,
  description,
  cancelLabel,
  confirmLabel,
  busy,
  onCancel,
  onConfirm,
}: {
  title: string;
  description: string;
  cancelLabel: string;
  confirmLabel: string;
  busy: boolean;
  onCancel: () => void;
  onConfirm: () => void;
}) {
  return (
    <DialogShell open dismissible={!busy} onClose={onCancel} panelClassName="p-6">
      <Dialog.Title className="text-[18px] font-extrabold tracking-[var(--tracking-medium)] text-[var(--color-text-strong)]">
        {title}
      </Dialog.Title>
      <Dialog.Description className="mt-2 text-[14px] text-[var(--color-text-muted)]">
        {description}
      </Dialog.Description>
      <div className="mt-5 flex justify-end gap-2">
        <Button type="button" variant="secondary" onClick={onCancel} disabled={busy}>
          {cancelLabel}
        </Button>
        <Button type="button" variant="danger" loading={busy} onClick={onConfirm}>
          {confirmLabel}
        </Button>
      </div>
    </DialogShell>
  );
}
