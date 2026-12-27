"use client";

import { Dialog, DialogBackdrop, DialogPanel } from "@headlessui/react";
import type { ReactNode } from "react";
import { cn } from "../../lib/cn";

type DialogShellProps = {
  open: boolean;
  onClose: () => void;
  dismissible?: boolean;
  children: ReactNode;
  panelClassName?: string;
  layout?: "modal" | "drawer" | "fullscreen";
  panelUi?: string;
};

export function DialogShell({
  open,
  onClose,
  dismissible = true,
  children,
  panelClassName,
  layout = "modal",
  panelUi,
}: DialogShellProps) {
  return (
    <Dialog
      open={open}
      onClose={() => {
        if (dismissible) onClose();
      }}
      className="relative z-50"
    >
      <DialogBackdrop
        transition
        className="fixed inset-0 bg-black/40 transition-opacity duration-150 data-closed:opacity-0 motion-reduce:transition-none"
      />
      <div className={cn("fixed inset-0", layout === "modal" ? "overflow-y-auto" : "overflow-hidden")}>
        <div
          className={cn(
            "flex min-h-full",
            layout === "modal" && "items-center justify-center p-4",
            layout === "drawer" && "justify-end",
          )}
        >
          <DialogPanel
            transition
            data-ui={panelUi}
            className={cn(
              "w-full min-w-0 bg-[var(--color-surface-default)] shadow-[var(--shadow-raised)] transition-[opacity,translate] duration-150 data-closed:opacity-0 motion-reduce:transition-none",
              layout === "modal" &&
                "max-w-md rounded-[var(--radius-xl)] border border-[var(--color-border-subtle)] motion-safe:data-closed:translate-y-2",
              layout === "drawer" &&
                "flex h-dvh flex-col border-l border-[var(--color-border-subtle)] motion-safe:data-closed:translate-x-full md:max-w-md lg:max-w-lg",
              layout === "fullscreen" && "flex h-dvh flex-col overflow-hidden",
              panelClassName,
            )}
          >
            {children}
          </DialogPanel>
        </div>
      </div>
    </Dialog>
  );
}
