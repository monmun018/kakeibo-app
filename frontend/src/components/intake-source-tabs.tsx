"use client";

import { FileText, Mail, ScanSearch } from "lucide-react";
import Link from "next/link";
import { cn } from "../lib/cn";
import { useI18n } from "./i18n-provider";

export type IntakeSourceTabId = "receipts" | "email" | "ic-pdf";

type IntakeSourceTabsProps = {
  active: IntakeSourceTabId;
  className?: string;
};

const INTAKE_TABS = [
  {
    id: "receipts" as const,
    href: "/tools/receipt-ocr",
    labelKey: "intake.tabs.receipts",
    icon: ScanSearch,
  },
  {
    id: "email" as const,
    href: "/tools/mail-import",
    labelKey: "intake.tabs.email",
    icon: Mail,
  },
  {
    id: "ic-pdf" as const,
    href: "/tools/import-pdf/history",
    labelKey: "intake.tabs.icPdf",
    icon: FileText,
  },
];

export function IntakeSourceTabs({ active, className }: IntakeSourceTabsProps) {
  const { t } = useI18n();

  return (
    <nav
      aria-label={t("intake.sourcesNav")}
      className={cn("border-b border-[var(--color-border-subtle)]", className)}
    >
      <div className="flex min-w-0 items-center gap-1 overflow-x-auto no-scrollbar">
        {INTAKE_TABS.map(({ id, href, labelKey, icon: Icon }) => {
          const isActive = id === active;
          return (
            <Link
              key={id}
              href={href}
              aria-current={isActive ? "page" : undefined}
              className={cn(
                "inline-flex min-h-11 shrink-0 items-center gap-2 whitespace-nowrap rounded-t-[8px] border-b-2 px-3.5 text-sm transition-colors focus-visible:outline-none focus-visible:ring-4 focus-visible:ring-[var(--focus-ring)]",
                isActive
                  ? "border-[var(--color-primary-800)] font-semibold text-[var(--brand-strong)]"
                  : "border-transparent font-medium text-[var(--color-text-muted)] hover:border-[var(--color-border-strong)] hover:text-[var(--color-text-strong)]",
              )}
            >
              <Icon className="h-4 w-4 shrink-0" aria-hidden="true" />
              <span>{t(labelKey)}</span>
            </Link>
          );
        })}
      </div>
    </nav>
  );
}
