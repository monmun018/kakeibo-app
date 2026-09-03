"use client";

import React, { useEffect, useState } from "react";
import Link from "next/link";
import {
  AlertCircle,
  ArrowRight,
  CheckCircle2,
  ChevronRight,
  FileSpreadsheet,
  Landmark,
  Sliders,
  Sparkles,
} from "lucide-react";
import { Surface } from "../../components/ui/surface";
import { formatMoney } from "../../lib/money-format";
import { getMufgSetup } from "./api";
import type { MufgSetupResponse } from "./model";

export function MufgHubScreen() {
  const [setup, setSetup] = useState<MufgSetupResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    getMufgSetup()
      .then(setSetup)
      .catch((err) => setError(err instanceof Error ? err.message : "Failed to load MUFG setup"))
      .finally(() => setLoading(false));
  }, []);

  if (loading) {
    return (
      <div className="mx-auto max-w-4xl space-y-6 py-6 animate-pulse">
        <div className="space-y-2">
          <div className="h-7 w-48 rounded-lg bg-[var(--color-surface-muted)]" />
          <div className="h-4 w-80 max-w-full rounded bg-[var(--color-surface-muted)]" />
        </div>
        <div className="h-64 rounded-[var(--radius-xl)] bg-[var(--color-surface-muted)]" />
        <div className="h-44 rounded-[var(--radius-xl)] bg-[var(--color-surface-muted)]" />
      </div>
    );
  }

  const activeRuleCount = setup?.availableRules.filter((rule) => rule.enabled).length ?? 0;

  return (
    <div className="mx-auto max-w-4xl space-y-7 pb-12 pt-3 sm:pt-5">
      <header className="space-y-2">
        <div className="flex items-center gap-3">
          <span className="inline-flex h-9 w-9 shrink-0 items-center justify-center rounded-full bg-red-600 text-[10px] font-bold text-white">
            MUFG
          </span>
          <div>
            <h1 className="text-xl font-bold tracking-tight text-[var(--color-text-strong)] sm:text-2xl">
              MUFG 明細連携
            </h1>
            <p className="text-xs text-[var(--color-text-muted)] sm:text-sm">
              銀行明細を確認して、安全に家計簿へ取り込みます。
            </p>
          </div>
        </div>
      </header>

      {error ? (
        <div
          role="alert"
          className="flex items-start gap-3 rounded-xl border border-red-200 bg-red-50 p-4 text-sm text-red-700"
        >
          <AlertCircle className="mt-0.5 h-4 w-4 shrink-0" />
          <span>{error}</span>
        </div>
      ) : null}

      {setup?.ready ? (
        <Surface padding="none" className="overflow-hidden">
          <div className="flex items-center justify-between gap-4 border-b border-[var(--color-border-subtle)] px-5 py-4 sm:px-6">
            <div className="flex items-center gap-3">
              <span className="inline-flex h-9 w-9 items-center justify-center rounded-xl bg-[var(--color-primary-100)] text-[var(--color-primary-800)]">
                <Landmark className="h-4 w-4" />
              </span>
              <div>
                <h2 className="text-sm font-semibold text-[var(--color-text-strong)]">連携口座</h2>
                <p className="text-xs text-[var(--color-text-muted)]">{setup.eligibleAccounts.length} 口座</p>
              </div>
            </div>
            <span className="inline-flex items-center gap-1.5 rounded-full bg-emerald-50 px-2.5 py-1 text-xs font-semibold text-emerald-700">
              <CheckCircle2 className="h-3.5 w-3.5" />
              利用可能
            </span>
          </div>

          <div className="divide-y divide-[var(--color-border-subtle)]">
            {setup.eligibleAccounts.map((account) => (
              <div key={account.id} className="flex items-center justify-between gap-4 px-5 py-5 sm:px-6">
                <div className="min-w-0">
                  <p className="truncate text-base font-semibold text-[var(--color-text-strong)]">
                    {account.name}
                  </p>
                  <p className="mt-0.5 text-xs text-[var(--color-text-muted)]">
                    三菱UFJ銀行 · {account.currency}
                  </p>
                </div>
                <div className="shrink-0 text-right">
                  <p className="text-[11px] font-medium text-[var(--color-text-muted)]">現在残高</p>
                  <p className="mt-0.5 font-mono text-lg font-bold tabular-nums text-[var(--color-text-strong)] sm:text-xl">
                    {formatMoney(account.currentBalance, account.currency, { locale: "ja-JP" })}
                  </p>
                </div>
              </div>
            ))}
          </div>

          <div className="flex flex-col gap-3 border-t border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)]/45 px-5 py-4 sm:flex-row sm:items-center sm:justify-between sm:px-6">
            <div className="flex items-start gap-2 text-xs text-[var(--color-text-muted)] sm:text-sm">
              <FileSpreadsheet className="mt-0.5 h-4 w-4 shrink-0" />
              <span>CSVを確認してから登録するため、重複や分類内容を事前に確認できます。</span>
            </div>
            <Link
              href="/banks/mufg/import"
              className="inline-flex h-10 shrink-0 items-center justify-center gap-2 rounded-xl bg-red-600 px-5 text-sm font-semibold text-white transition hover:bg-red-700 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-red-500 focus-visible:ring-offset-2"
            >
              明細を取り込む
              <ArrowRight className="h-4 w-4" />
            </Link>
          </div>
        </Surface>
      ) : setup ? (
        <Surface padding="lg" className="flex flex-col gap-5 sm:flex-row sm:items-center sm:justify-between">
          <div className="flex items-start gap-3">
            <span className="inline-flex h-10 w-10 shrink-0 items-center justify-center rounded-xl bg-amber-50 text-amber-700">
              <AlertCircle className="h-5 w-5" />
            </span>
            <div>
              <h2 className="font-semibold text-[var(--color-text-strong)]">MUFG 口座の登録が必要です</h2>
              <p className="mt-1 text-sm text-[var(--color-text-muted)]">
                連携する三菱UFJ銀行の口座を作成すると、明細を取り込めます。
              </p>
            </div>
          </div>
          <Link
            href="/accounts?create=1&providerCode=101&type=bank&currency=JPY&name=三菱UFJ銀行"
            className="inline-flex h-10 shrink-0 items-center justify-center rounded-xl bg-[var(--color-primary-800)] px-4 text-sm font-semibold text-white transition hover:bg-[var(--color-primary-900)]"
          >
            MUFG口座を作成
          </Link>
        </Surface>
      ) : null}

      {setup?.ready ? (
        <section aria-labelledby="automation-heading" className="space-y-3">
          <div className="flex items-end justify-between gap-4">
            <div>
              <h2 id="automation-heading" className="text-base font-bold text-[var(--color-text-strong)]">
                自動分類
              </h2>
              <p className="mt-0.5 text-xs text-[var(--color-text-muted)]">
                {activeRuleCount} 件のルールが有効
              </p>
            </div>
            <Link
              href="/banks/mufg/rules"
              className="inline-flex items-center gap-1 text-sm font-semibold text-[var(--color-primary-800)] hover:underline"
            >
              ルールを確認
              <ChevronRight className="h-4 w-4" />
            </Link>
          </div>

          <Surface padding="none" className="overflow-hidden">
            <Link
              href="/banks/mufg/rules"
              className="flex items-center justify-between gap-4 px-5 py-4 transition hover:bg-[var(--color-surface-muted)] sm:px-6"
            >
              <span className="flex min-w-0 items-center gap-3">
                <span className="inline-flex h-9 w-9 shrink-0 items-center justify-center rounded-xl bg-[var(--color-primary-100)] text-[var(--color-primary-800)]">
                  <Sliders className="h-4 w-4" />
                </span>
                <span className="min-w-0">
                  <span className="block text-sm font-semibold text-[var(--color-text-strong)]">
                    インポートルール
                  </span>
                  <span className="block truncate text-xs text-[var(--color-text-muted)]">
                    摘要に応じて振替先やカテゴリを提案します
                  </span>
                </span>
              </span>
              <ChevronRight className="h-4 w-4 shrink-0 text-[var(--color-text-muted)]" />
            </Link>

            {setup.availableTemplates.length > 0 ? (
              <div className="border-t border-[var(--color-border-subtle)]">
                <div className="flex items-center gap-2 px-5 pb-2 pt-4 sm:px-6">
                  <Sparkles className="h-3.5 w-3.5 text-amber-500" />
                  <h3 className="text-xs font-semibold uppercase tracking-wide text-[var(--color-text-muted)]">
                    利用できるテンプレート
                  </h3>
                </div>
                <div className="divide-y divide-[var(--color-border-subtle)]">
                  {setup.availableTemplates.map((template) => (
                    <div
                      key={template.key}
                      className="flex items-start justify-between gap-4 px-5 py-3.5 sm:px-6"
                    >
                      <div className="min-w-0">
                        <p className="text-sm font-semibold text-[var(--color-text-strong)]">
                          {template.name}
                        </p>
                        <p className="mt-0.5 line-clamp-2 text-xs text-[var(--color-text-muted)]">
                          {template.description}
                        </p>
                      </div>
                      <span className="shrink-0 rounded-full border border-[var(--color-border-subtle)] px-2 py-0.5 text-[10px] font-semibold text-[var(--color-text-muted)]">
                        {template.actionKind === "transfer_target" ? "振替" : "カテゴリ"}
                      </span>
                    </div>
                  ))}
                </div>
              </div>
            ) : null}
          </Surface>
        </section>
      ) : null}
    </div>
  );
}
