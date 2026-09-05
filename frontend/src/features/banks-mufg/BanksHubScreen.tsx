"use client";

import React, { useEffect, useMemo, useState } from "react";
import Link from "next/link";
import {
  AlertCircle,
  CheckCircle2,
  ChevronRight,
  FileSpreadsheet,
  Landmark,
  List,
  Plus,
  Sliders,
  Upload,
} from "lucide-react";
import { Surface } from "../../components/ui/surface";
import { useI18n } from "../../components/i18n-provider";
import { usePageHeader } from "../../hooks/use-page-header";
import { formatMoney } from "../../lib/money-format";
import { getMufgSetup } from "./api";
import type { MufgSetupResponse } from "./model";

export function BanksHubScreen() {
  const { t } = useI18n();
  const [setup, setSetup] = useState<MufgSetupResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  usePageHeader({
    title: t("nav.bankIntegration"),
    actions: (
      <div className="flex items-center gap-2">
        <Link
          href="/banks/mufg/import"
          className="inline-flex h-9 items-center justify-center gap-1.5 rounded-[12px] bg-[var(--color-primary-800)] px-3.5 text-xs font-semibold text-white shadow-[var(--shadow-button-primary)] transition hover:bg-[var(--color-primary-900)] sm:text-sm"
        >
          <Upload className="h-3.5 w-3.5" />
          <span className="hidden sm:inline">明細インポート</span>
          <span className="sm:hidden">インポート</span>
        </Link>
      </div>
    ),
  });

  useEffect(() => {
    getMufgSetup()
      .then(setSetup)
      .catch((err) => setError(err instanceof Error ? err.message : "Failed to load bank setup"))
      .finally(() => setLoading(false));
  }, []);

  const totalBalance = useMemo(() => {
    if (!setup?.eligibleAccounts || setup.eligibleAccounts.length === 0) return 0;
    return setup.eligibleAccounts.reduce((sum, acc) => sum + (acc.currentBalance ?? 0), 0);
  }, [setup]);

  const activeRuleCount = setup?.availableRules.filter((rule) => rule.enabled).length ?? 0;

  if (loading) {
    return (
      <div className="mx-auto max-w-5xl space-y-6 py-6 animate-pulse">
        <div className="grid gap-4 sm:grid-cols-3">
          <div className="h-24 rounded-[var(--radius-xl)] bg-[var(--color-surface-muted)]" />
          <div className="h-24 rounded-[var(--radius-xl)] bg-[var(--color-surface-muted)]" />
          <div className="h-24 rounded-[var(--radius-xl)] bg-[var(--color-surface-muted)]" />
        </div>
        <div className="h-64 rounded-[var(--radius-xl)] bg-[var(--color-surface-muted)]" />
      </div>
    );
  }

  return (
    <div className="mx-auto max-w-5xl space-y-6 pb-12 pt-2 sm:pt-4">
      {error ? (
        <div
          role="alert"
          className="flex items-start gap-3 rounded-xl border border-red-200 bg-red-50 p-4 text-sm text-red-700 dark:border-red-900/40 dark:bg-red-950/20 dark:text-red-400"
        >
          <AlertCircle className="mt-0.5 h-4 w-4 shrink-0" />
          <span>{error}</span>
        </div>
      ) : null}

      {setup?.ready && setup.eligibleAccounts.length > 0 ? (
        <>
          {/* Summary Metric Cards */}
          <div className="grid gap-4 sm:grid-cols-3">
            <Surface padding="md" className="flex flex-col justify-between">
              <span className="text-xs font-medium text-[var(--color-text-muted)]">連携銀行の合計残高</span>
              <p className="mt-2 font-mono text-2xl font-bold tracking-tight text-[var(--color-text-strong)] tabular-nums">
                {formatMoney(totalBalance, setup.eligibleAccounts[0]?.currency || "JPY", { locale: "ja-JP" })}
              </p>
            </Surface>

            <Surface padding="md" className="flex flex-col justify-between">
              <span className="text-xs font-medium text-[var(--color-text-muted)]">登録口座数</span>
              <div className="mt-2 flex items-baseline gap-2">
                <span className="font-mono text-2xl font-bold tracking-tight text-[var(--color-text-strong)]">
                  {setup.eligibleAccounts.length}
                </span>
                <span className="text-xs text-[var(--color-text-muted)]">口座</span>
              </div>
            </Surface>

            <Surface padding="md" className="flex flex-col justify-between">
              <span className="text-xs font-medium text-[var(--color-text-muted)]">連携ステータス</span>
              <div className="mt-2 flex items-center gap-2">
                <span className="inline-flex items-center gap-1.5 rounded-full bg-emerald-50 px-2.5 py-1 text-xs font-semibold text-emerald-700 dark:bg-emerald-950/40 dark:text-emerald-300">
                  <CheckCircle2 className="h-3.5 w-3.5" />
                  利用可能
                </span>
              </div>
            </Surface>
          </div>

          {/* Connected Bank Accounts List */}
          <section aria-labelledby="accounts-heading" className="space-y-3">
            <div className="flex items-center justify-between">
              <div>
                <h2 id="accounts-heading" className="text-base font-bold text-[var(--color-text-strong)]">
                  連携口座一覧
                </h2>
                <p className="text-xs text-[var(--color-text-muted)]">
                  口座を選択して明細の取り込みや取引履歴の確認ができます
                </p>
              </div>
              <Link
                href="/accounts?create=1&providerCode=101&type=bank&currency=JPY&name=三菱UFJ銀行"
                className="inline-flex items-center gap-1.5 rounded-xl border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 py-1.5 text-xs font-semibold text-[var(--color-text-strong)] transition hover:bg-[var(--color-surface-muted)]"
              >
                <Plus className="h-3.5 w-3.5" />
                口座を追加
              </Link>
            </div>

            <div className="grid gap-4 sm:grid-cols-2">
              {setup.eligibleAccounts.map((account) => (
                <Surface
                  key={account.id}
                  padding="md"
                  className="flex flex-col justify-between gap-5 transition-shadow hover:shadow-[var(--shadow-card)]"
                >
                  <div>
                    <div className="flex items-start justify-between gap-3">
                      <div className="flex items-center gap-3">
                        <span className="inline-flex h-10 w-10 shrink-0 items-center justify-center rounded-xl bg-[var(--color-primary-100)] text-[var(--color-primary-800)] dark:bg-[rgba(44,184,150,0.18)] dark:text-[var(--color-primary-500)]">
                          <Landmark className="h-5 w-5" />
                        </span>
                        <div className="min-w-0">
                          <h3 className="truncate text-base font-semibold text-[var(--color-text-strong)]">
                            {account.name}
                          </h3>
                          <div className="mt-0.5 flex items-center gap-1.5 text-xs text-[var(--color-text-muted)]">
                            <span>三菱UFJ銀行</span>
                            <span>·</span>
                            <span>{account.currency}</span>
                            <span className="inline-flex items-center rounded-md bg-[var(--color-surface-soft)] px-1.5 py-0.5 text-[10px] font-semibold text-[var(--color-text-muted)]">
                              MUFG
                            </span>
                          </div>
                        </div>
                      </div>

                      <span className="inline-flex items-center gap-1 rounded-full bg-emerald-50 px-2 py-0.5 text-[11px] font-medium text-emerald-700 dark:bg-emerald-950/40 dark:text-emerald-300">
                        連携中
                      </span>
                    </div>

                    <div className="mt-4 rounded-xl bg-[var(--color-surface-muted)]/50 p-3">
                      <span className="text-[11px] font-medium text-[var(--color-text-muted)]">現在残高</span>
                      <p className="mt-0.5 font-mono text-xl font-bold tabular-nums text-[var(--color-text-strong)] sm:text-2xl">
                        {formatMoney(account.currentBalance, account.currency, { locale: "ja-JP" })}
                      </p>
                    </div>
                  </div>

                  <div className="flex items-center gap-2 border-t border-[var(--color-border-subtle)] pt-3">
                    <Link
                      href={`/banks/mufg/import?accountId=${encodeURIComponent(account.id)}`}
                      className="inline-flex h-9 flex-1 items-center justify-center gap-1.5 rounded-xl bg-[var(--color-primary-800)] px-3 text-xs font-semibold text-white shadow-[var(--shadow-button-primary)] transition hover:bg-[var(--color-primary-900)] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[var(--focus-ring)]"
                    >
                      <FileSpreadsheet className="h-3.5 w-3.5" />
                      <span>明細を取り込む</span>
                    </Link>

                    <Link
                      href={`/transactions?accountId=${encodeURIComponent(account.id)}`}
                      className="inline-flex h-9 items-center justify-center gap-1.5 rounded-xl border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 text-xs font-semibold text-[var(--color-text-strong)] transition hover:bg-[var(--color-surface-muted)] hover:border-[var(--color-border-strong)] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[var(--focus-ring)]"
                      title="この口座の取引履歴を表示"
                    >
                      <List className="h-3.5 w-3.5 text-[var(--color-text-muted)]" />
                      <span>取引履歴</span>
                    </Link>
                  </div>
                </Surface>
              ))}
            </div>
          </section>

          {/* Automation Rules Shortcut */}
          <section aria-labelledby="rules-heading" className="space-y-3">
            <div className="flex items-end justify-between gap-4">
              <div>
                <h2 id="rules-heading" className="text-base font-bold text-[var(--color-text-strong)]">
                  自動分類設定
                </h2>
                <p className="text-xs text-[var(--color-text-muted)]">
                  明細の摘要に応じて振替先口座や費目カテゴリを自動判定します（{activeRuleCount} 件が有効）
                </p>
              </div>
              <Link
                href="/banks/mufg/rules"
                className="inline-flex items-center gap-1 text-xs font-semibold text-[var(--color-primary-800)] hover:underline dark:text-[var(--color-primary-500)]"
              >
                ルール一覧
                <ChevronRight className="h-3.5 w-3.5" />
              </Link>
            </div>

            <Surface padding="none" className="overflow-hidden">
              <Link
                href="/banks/mufg/rules"
                className="flex items-center justify-between gap-4 px-5 py-4 transition hover:bg-[var(--color-surface-muted)] sm:px-6"
              >
                <div className="flex min-w-0 items-center gap-3">
                  <span className="inline-flex h-9 w-9 shrink-0 items-center justify-center rounded-xl bg-[var(--color-primary-100)] text-[var(--color-primary-800)] dark:bg-[rgba(44,184,150,0.18)] dark:text-[var(--color-primary-500)]">
                    <Sliders className="h-4 w-4" />
                  </span>
                  <div className="min-w-0">
                    <span className="block text-sm font-semibold text-[var(--color-text-strong)]">
                      インポートルール・自動仕訳
                    </span>
                    <span className="block truncate text-xs text-[var(--color-text-muted)]">
                      給与受取、カード引き落とし、口座間振替などのルールを管理
                    </span>
                  </div>
                </div>
                <div className="flex items-center gap-2">
                  <span className="hidden text-xs text-[var(--color-text-muted)] sm:inline">
                    {activeRuleCount} 件設定中
                  </span>
                  <ChevronRight className="h-4 w-4 shrink-0 text-[var(--color-text-muted)]" />
                </div>
              </Link>
            </Surface>
          </section>
        </>
      ) : setup ? (
        /* Empty State: No bank accounts configured yet */
        <Surface padding="lg" className="flex flex-col items-center justify-center py-12 text-center">
          <div className="inline-flex h-14 w-14 items-center justify-center rounded-2xl bg-[var(--color-primary-100)] text-[var(--color-primary-800)] dark:bg-[rgba(44,184,150,0.18)] dark:text-[var(--color-primary-500)]">
            <Landmark className="h-7 w-7" />
          </div>
          <h2 className="mt-4 text-lg font-bold text-[var(--color-text-strong)]">銀行口座の登録が必要です</h2>
          <p className="mt-1.5 max-w-md text-sm text-[var(--color-text-muted)]">
            三菱UFJ銀行などの口座を登録すると、CSV明細の安全な一括取り込みや自動仕訳機能をご利用いただけます。
          </p>
          <div className="mt-6 flex flex-wrap items-center justify-center gap-3">
            <Link
              href="/accounts?create=1&providerCode=101&type=bank&currency=JPY&name=三菱UFJ銀行"
              className="inline-flex h-10 items-center justify-center gap-2 rounded-xl bg-[var(--color-primary-800)] px-5 text-sm font-semibold text-white shadow-[var(--shadow-button-primary)] transition hover:bg-[var(--color-primary-900)]"
            >
              <Plus className="h-4 w-4" />
              MUFG口座を作成
            </Link>
          </div>
        </Surface>
      ) : null}
    </div>
  );
}
