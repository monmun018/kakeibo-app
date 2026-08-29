"use client";

import type { ComponentProps, ReactNode } from "react";
import { Plus } from "lucide-react";
import Link from "next/link";
import { useI18n } from "./i18n-provider";
import { cn } from "../lib/cn";

type Props = Omit<ComponentProps<typeof Link>, "children" | "href"> & {
  href?: ComponentProps<typeof Link>["href"];
  label?: ReactNode;
};

/**
 * Shared entry action for creating a transaction.
 * Keeps the responsive icon-only treatment and translated label consistent across page headers.
 */
export function AddTransactionButton({ href = "/transactions/new", label, className, ...props }: Props) {
  const { t } = useI18n();
  const resolvedLabel = label ?? t("nav.addTransaction");
  const accessibleLabel = typeof resolvedLabel === "string" ? resolvedLabel : t("nav.addTransaction");

  return (
    <Link
      {...props}
      href={href}
      data-ui="add-transaction-button"
      aria-label={accessibleLabel}
      className={cn(
        "inline-flex h-10 w-10 shrink-0 items-center justify-center gap-1.5 whitespace-nowrap rounded-[12px] border border-[var(--color-primary-200)] bg-[var(--color-surface-default)] text-sm font-semibold text-[var(--color-primary-800)] shadow-xs transition hover:bg-[var(--color-primary-50)] focus-visible:outline-none focus-visible:ring-4 focus-visible:ring-[var(--focus-ring)] sm:w-auto sm:px-4",
        className,
      )}
    >
      <Plus className="h-4 w-4 shrink-0" aria-hidden="true" />
      <span className="hidden sm:inline">{resolvedLabel}</span>
    </Link>
  );
}
