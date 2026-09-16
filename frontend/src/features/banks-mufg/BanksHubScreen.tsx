"use client";

import React, { useEffect, useState } from "react";
import Link from "next/link";
import {
  AlertCircle,
  ChevronRight,
  FileSpreadsheet,
  Landmark,
  List,
  Plus,
  Sliders,
  Upload,
} from "lucide-react";
import { Surface } from "../../components/ui/surface";
import { Button } from "../../components/ui/button";
import { useI18n } from "../../components/i18n-provider";
import { usePageHeader } from "../../hooks/use-page-header";
import { formatMoney } from "../../lib/money-format";
import { getMufgSetup } from "./api";
import type { MufgSetupResponse } from "./model";
import { AddBankAccountDialog } from "./AddBankAccountDialog";

const actionClass =
  "inline-flex min-h-11 items-center justify-center gap-2 rounded-xl px-3 py-2 text-sm sm:px-4 font-semibold transition-colors motion-reduce:transition-none focus-visible:outline-none focus-visible:ring-4 focus-visible:ring-[var(--focus-ring)]";
const secondaryClass = `${actionClass} border border-[var(--color-border-default)] bg-[var(--color-surface-default)] text-[var(--color-text-strong)] hover:bg-[var(--color-surface-muted)]`;
const primaryClass = `${actionClass} bg-[var(--color-primary-800)] text-[var(--color-text-inverse)] hover:bg-[var(--color-primary-900)]`;

export function BanksHubScreen() {
  const { t } = useI18n();
  const [setup, setSetup] = useState<MufgSetupResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(false);
  const [reloadKey, setReloadKey] = useState(0);
  const [isAddModalOpen, setIsAddModalOpen] = useState(false);
  const ready = Boolean(setup?.ready && setup.eligibleAccounts.length);

  usePageHeader(
    {
      title: t("nav.bankIntegration"),
      actions: ready ? (
        <Link href="/banks/mufg/import" className={primaryClass}>
          <Upload aria-hidden="true" className="h-4 w-4" />
          <span>明細インポート</span>
        </Link>
      ) : undefined,
    },
    [ready, t],
  );

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    setError(false);
    getMufgSetup()
      .then((data) => {
        if (!cancelled) setSetup(data);
      })
      .catch(() => {
        if (!cancelled) setError(true);
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [reloadKey]);

  const activeRuleCount = setup?.availableRules.filter((rule) => rule.enabled).length ?? 0;

  if (loading) {
    return (
      <div role="status" className="mx-auto max-w-5xl space-y-6 py-4">
        <span className="sr-only">口座情報を読み込み中</span>
        <div aria-hidden="true" className="space-y-6 motion-safe:animate-pulse">
          <div className="h-28 rounded-2xl bg-[var(--color-surface-muted)]" />
          <div className="h-64 rounded-2xl bg-[var(--color-surface-muted)]" />
        </div>
      </div>
    );
  }

  return (
    <div className="mx-auto max-w-5xl space-y-6 pb-8 pt-2 sm:pt-4">
      {error ? (
        <Surface className="space-y-4">
          <p role="alert" className="flex items-start gap-2 text-sm text-[var(--color-text-strong)]">
            <AlertCircle aria-hidden="true" className="h-5 w-5 shrink-0 text-[var(--color-error-700)]" />
            口座情報を読み込めませんでした。接続を確認して、もう一度お試しください。
          </p>
          <Button variant="secondary" size="lg" onClick={() => setReloadKey((key) => key + 1)}>
            再読み込み
          </Button>
        </Surface>
      ) : ready && setup ? (
        <>
          <section aria-labelledby="accounts-heading" className="space-y-4">
            <div className="flex flex-wrap items-center justify-between gap-3">
              <div className="flex flex-wrap items-center gap-2">
                <h2 id="accounts-heading" className="text-base font-semibold text-[var(--color-text-strong)]">
                  登録済みのMUFG口座
                </h2>
                <span className="rounded-full bg-[var(--color-surface-soft)] px-2.5 py-1 text-xs font-medium text-[var(--color-text-muted)]">
                  {setup.eligibleAccounts.length} 口座
                </span>
              </div>
              <button
                type="button"
                onClick={() => setIsAddModalOpen(true)}
                className={secondaryClass}
              >
                <Plus aria-hidden="true" className="h-4 w-4" />
                口座を追加
              </button>
            </div>
            <Surface
              padding="none"
              as="ul"
              className="divide-y divide-[var(--color-border-subtle)] overflow-hidden"
            >
              {setup.eligibleAccounts.map((account) => (
                <li key={account.id} className="space-y-4 p-4 sm:p-5">
                  <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
                    <div className="flex min-w-0 items-start gap-3">
                      <span className="inline-flex h-11 w-11 shrink-0 items-center justify-center rounded-xl bg-[var(--color-surface-soft)] text-[var(--color-text-base)]">
                        <Landmark aria-hidden="true" className="h-5 w-5" />
                      </span>
                      <div className="min-w-0 space-y-1">
                        <h3 className="break-words text-base font-semibold text-[var(--color-text-strong)] [overflow-wrap:anywhere]">
                          {account.name}
                        </h3>
                        <p className="text-sm text-[var(--color-text-muted)]">
                          三菱UFJ銀行 · {account.currency}
                        </p>
                      </div>
                    </div>
                    <div className="min-w-0 sm:shrink-0 sm:text-right">
                      <p className="text-xs text-[var(--color-text-muted)]">家計簿の残高</p>
                      <p className="mt-1 break-words text-2xl font-semibold tabular-nums tracking-tight text-[var(--color-text-strong)]">
                        {formatMoney(account.currentBalance, account.currency, { locale: "ja-JP" })}
                      </p>
                    </div>
                  </div>
                  <div className="flex flex-wrap gap-2 sm:justify-end">
                    <Link
                      href={`/banks/mufg/import?accountId=${encodeURIComponent(account.id)}`}
                      className={`${secondaryClass} flex-1 sm:flex-none`}
                      aria-label={`${account.name}の明細を取り込む`}
                    >
                      <FileSpreadsheet aria-hidden="true" className="h-4 w-4" />
                      明細を取り込む
                    </Link>
                    <Link
                      href={`/transactions?accountId=${encodeURIComponent(account.id)}`}
                      className={`${actionClass} flex-1 text-[var(--color-text-base)] hover:bg-[var(--color-surface-muted)] sm:flex-none`}
                      aria-label={`${account.name}の取引履歴`}
                    >
                      <List aria-hidden="true" className="h-4 w-4" />
                      取引履歴
                    </Link>
                  </div>
                </li>
              ))}
            </Surface>
          </section>
          <Surface padding="none">
            <Link
              href="/banks/mufg/rules"
              className="flex items-center gap-3 rounded-[var(--radius-xl)] p-4 transition-colors hover:bg-[var(--color-surface-muted)] focus-visible:outline-none focus-visible:ring-4 focus-visible:ring-[var(--focus-ring)] sm:p-5"
            >
              <Sliders aria-hidden="true" className="h-5 w-5 shrink-0 text-[var(--color-text-muted)]" />
              <div className="min-w-0 flex-1 space-y-1">
                <h2 className="text-sm font-semibold text-[var(--color-text-strong)]">
                  インポートルール・自動仕訳
                </h2>
                <p className="text-sm leading-relaxed text-[var(--color-text-muted)]">
                  摘要からカテゴリや振替先を自動分類 · {activeRuleCount} 件が有効
                </p>
              </div>
              <ChevronRight aria-hidden="true" className="h-4 w-4 shrink-0 text-[var(--color-text-muted)]" />
            </Link>
          </Surface>
        </>
      ) : setup ? (
        <Surface padding="lg" className="flex flex-col items-center py-12 text-center">
          <Landmark aria-hidden="true" className="h-8 w-8 text-[var(--color-text-muted)]" />
          <h2 className="mt-4 text-lg font-semibold text-[var(--color-text-strong)]">
            銀行口座の登録が必要です
          </h2>
          <p className="mt-2 max-w-md text-sm leading-relaxed text-[var(--color-text-muted)]">
            まず三菱UFJ銀行の円口座を登録してください。登録後にCSV明細の取り込みと自動分類を利用できます。
          </p>
          <button
            type="button"
            onClick={() => setIsAddModalOpen(true)}
            className={`${primaryClass} mt-6`}
          >
            <Plus aria-hidden="true" className="h-4 w-4" />
            MUFG口座を作成
          </button>
        </Surface>
      ) : null}

      <AddBankAccountDialog
        open={isAddModalOpen}
        onClose={() => setIsAddModalOpen(false)}
        onCreated={() => setReloadKey((key) => key + 1)}
      />
    </div>
  );
}
