"use client";

import { Archive, ArchiveRestore, Pencil, Trash2 } from "lucide-react";
import { getCategoryIcon } from "../../../lib/category-icons";
import { MoneyText } from "../../../components/ui/money-text";
import { ActionMenu } from "../../../components/ui/action-menu";
import { useI18n } from "../../../components/i18n-provider";
import type { Account } from "../model";

type Props = {
  account: Account;
  onEdit: (account: Account) => void;
  onDelete: (account: Account) => void;
  onArchive?: (account: Account) => void;
  onUnarchive?: (account: Account) => void;
};

export function AccountCard({ account, onEdit, onDelete, onArchive, onUnarchive }: Props) {
  const { t } = useI18n();
  const Icon = getCategoryIcon(account.icon || "wallet");
  const balance = account.currentBalance ?? account.startingBalance ?? 0;
  const isArchived = Boolean(account.archivedAt);

  const menuItems = isArchived
    ? [
        ...(onUnarchive
          ? [
              {
                label: t("accountsPage.actions.unarchive"),
                icon: ArchiveRestore,
                onClick: () => onUnarchive(account),
              },
            ]
          : []),
        {
          label: t("accountsPage.actions.safeDelete"),
          icon: Trash2,
          variant: "danger" as const,
          onClick: () => onDelete(account),
        },
      ]
    : [
        {
          label: t("transactions.buttons.edit"),
          icon: Pencil,
          onClick: () => onEdit(account),
        },
        ...(onArchive
          ? [
              {
                label: t("accountsPage.actions.archive"),
                icon: Archive,
                onClick: () => onArchive(account),
              },
            ]
          : []),
        {
          label: t("accountsPage.actions.safeDelete"),
          icon: Trash2,
          variant: "danger" as const,
          onClick: () => onDelete(account),
        },
      ];

  return (
    <div
      className={`group relative flex flex-col justify-between rounded-[18px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] p-5 shadow-[var(--shadow-soft)] transition-all duration-150 hover:border-[var(--color-border-strong)] hover:shadow-[var(--shadow-card)] ${
        isArchived ? "opacity-85 hover:opacity-100" : ""
      }`}
    >
      <div>
        <div className="flex items-start justify-between gap-3">
          <div className="flex items-center gap-3">
            <span
              className="inline-flex h-10 w-10 shrink-0 items-center justify-center rounded-[12px] border border-[var(--color-border-subtle)]"
              style={{
                backgroundColor: account.color ? `${account.color}18` : "var(--color-surface-muted)",
              }}
            >
              <Icon className="h-5 w-5" style={{ color: account.color || "var(--color-primary-600)" }} />
            </span>
            <div className="min-w-0">
              <div className="flex items-center gap-2">
                <h3 className="truncate text-base font-semibold text-[var(--color-text-strong)]">
                  {account.name}
                </h3>
                {isArchived ? (
                  <span className="inline-flex items-center rounded-full border border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)] px-2 py-0.5 text-[11px] font-medium text-[var(--color-text-muted)]">
                    {t("accountsPage.badges.archived")}
                  </span>
                ) : null}
              </div>
              <span className="inline-flex items-center gap-1.5 text-xs text-[var(--color-text-muted)]">
                <span className="capitalize">{account.type}</span>
                <span>·</span>
                <span>{account.currency}</span>
                {account.providerCode === 101 ? (
                  <>
                    <span>·</span>
                    <span className="inline-flex items-center rounded bg-red-100 px-1.5 py-0.2 text-[10px] font-bold text-red-700">
                      MUFG
                    </span>
                  </>
                ) : null}
              </span>
            </div>
          </div>

          <ActionMenu items={menuItems} />
        </div>
      </div>

      <div className="mt-5 border-t border-[var(--color-border-subtle)] pt-4">
        <span className="text-xs font-medium text-[var(--color-text-muted)]">
          {t("dashboard.cards.balance")}
        </span>
        <div className="mt-1 flex items-baseline justify-between">
          <span className="text-2xl font-bold tracking-tight text-[var(--color-text-strong)] tabular-nums">
            <MoneyText value={balance} currency={account.currency} />
          </span>
        </div>
      </div>
    </div>
  );
}

export function AddAccountCard({ onClick }: { onClick: () => void }) {
  const { t } = useI18n();

  return (
    <button
      type="button"
      onClick={onClick}
      className="flex min-h-[160px] flex-col items-center justify-center gap-2 rounded-[18px] border-2 border-dashed border-[var(--color-border-default)] bg-[var(--color-surface-muted)] p-5 text-[var(--color-text-muted)] transition-all hover:border-[var(--color-primary-400)] hover:bg-[var(--color-surface-default)] hover:text-[var(--color-primary-700)] focus-visible:outline-none focus-visible:ring-4 focus-visible:ring-[var(--focus-ring)]"
    >
      <div className="inline-flex h-10 w-10 items-center justify-center rounded-full bg-[var(--color-bg-emphasis)]">
        <span className="text-xl font-bold">+</span>
      </div>
      <span className="text-sm font-semibold">{t("accountsPage.actions.create")}</span>
    </button>
  );
}
