"use client";

import type { ComponentProps, ReactNode } from "react";
import { Plus } from "lucide-react";
import Link from "next/link";
import { useDevice } from "./device-provider";
import { useI18n } from "./i18n-provider";
import { cn } from "../lib/cn";

type Props = Omit<ComponentProps<typeof Link>, "children" | "href"> & {
  href?: ComponentProps<typeof Link>["href"];
  label?: ReactNode;
};

/**
 * Shared entry action for creating a transaction.
 * Renders a labeled desktop CTA on PC and a compact 40x40 icon button on mobile.
 */
export function AddTransactionButton({ href = "/transactions/new", label, className, ...props }: Props) {
  const { t } = useI18n();
  const isMobile = useDevice() === "mobile";
  const resolvedLabel = label ?? t("nav.addTransaction");
  const accessibleLabel = typeof resolvedLabel === "string" ? resolvedLabel : t("nav.addTransaction");

  return (
    <Link
      {...props}
      href={href}
      data-ui="add-transaction-button"
      aria-label={accessibleLabel}
      className={cn(
        "inline-flex h-10 shrink-0 items-center justify-center gap-1.5 whitespace-nowrap rounded-[12px] border border-[var(--color-primary-200)] bg-[var(--color-surface-default)] text-sm font-semibold text-[var(--color-primary-800)] shadow-xs transition hover:bg-[var(--color-primary-50)] focus-visible:outline-none focus-visible:ring-4 focus-visible:ring-[var(--focus-ring)]",
        isMobile ? "w-10" : "w-auto px-4",
        className,
      )}
    >
      <Plus className="h-4 w-4 shrink-0" aria-hidden="true" />
      {isMobile ? null : <span>{resolvedLabel}</span>}
    </Link>
  );
}
