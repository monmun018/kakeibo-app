"use client";

import { Menu, Transition } from "@headlessui/react";
import { Fragment, ComponentType, ReactNode } from "react";
import { MoreHorizontal } from "lucide-react";
import { cn } from "../../lib/cn";

export type ActionMenuItem = {
  label: ReactNode;
  icon?: ComponentType<{ className?: string }>;
  onClick: () => void;
  variant?: "default" | "danger";
  disabled?: boolean;
};

type Props = {
  items: ActionMenuItem[];
  align?: "left" | "right";
  className?: string;
};

export function ActionMenu({ items, align = "right", className }: Props) {
  return (
    <Menu as="div" className={cn("relative inline-block text-left", className)}>
      <Menu.Button
        type="button"
        className="inline-flex h-8 w-8 items-center justify-center rounded-[8px] text-[var(--color-text-muted)] transition-colors hover:bg-[var(--color-surface-muted)] hover:text-[var(--color-text-strong)] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[var(--focus-ring)]"
        aria-label="Actions"
      >
        <MoreHorizontal className="h-4 w-4" />
      </Menu.Button>

      <Transition
        as={Fragment}
        enter="transition ease-out duration-100"
        enterFrom="transform opacity-0 scale-95"
        enterTo="transform opacity-100 scale-100"
        leave="transition ease-in duration-75"
        leaveFrom="transform opacity-100 scale-100"
        leaveTo="transform opacity-0 scale-95"
      >
        <Menu.Items
          anchor={{
            to: align === "right" ? "bottom end" : "bottom start",
            gap: 4,
          }}
          className={cn(
            "z-50 min-w-[160px] rounded-[12px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] p-1 shadow-[var(--shadow-raised)] focus:outline-none",
          )}
        >
          {items.map((item, index) => {
            const Icon = item.icon;
            const isDanger = item.variant === "danger";

            return (
              <Menu.Item key={index} disabled={item.disabled}>
                {({ active, disabled }) => (
                  <button
                    type="button"
                    onClick={item.onClick}
                    disabled={disabled}
                    className={cn(
                      "flex w-full items-center gap-2 rounded-[8px] px-3 py-2 text-left text-sm transition-colors",
                      disabled && "opacity-40 cursor-not-allowed",
                      active
                        ? isDanger
                          ? "bg-[var(--color-error-50)] text-[var(--color-error-700)] font-medium"
                          : "bg-[var(--color-surface-muted)] text-[var(--color-text-strong)] font-medium"
                        : isDanger
                          ? "text-[var(--color-error-700)]"
                          : "text-[var(--color-text-base)]",
                    )}
                  >
                    {Icon ? (
                      <Icon
                        className={cn(
                          "h-4 w-4 shrink-0",
                          isDanger ? "text-[var(--color-error-700)]" : "text-[var(--color-text-muted)]",
                        )}
                      />
                    ) : null}
                    <span>{item.label}</span>
                  </button>
                )}
              </Menu.Item>
            );
          })}
        </Menu.Items>
      </Transition>
    </Menu>
  );
}
