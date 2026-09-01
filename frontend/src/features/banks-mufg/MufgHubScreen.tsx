"use client";

import React, { useEffect, useState } from "react";
import Link from "next/link";
import { Building2, FileSpreadsheet, Sliders, Sparkles, CheckCircle2, AlertCircle, ArrowRight } from "lucide-react";
import { Surface } from "../../components/ui/surface";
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
      <div className="mx-auto max-w-5xl space-y-6 py-6 animate-pulse">
        <div className="h-10 w-64 rounded-xl bg-[var(--color-surface-muted)]" />
        <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
          <div className="h-44 rounded-2xl bg-[var(--color-surface-muted)]" />
          <div className="h-44 rounded-2xl bg-[var(--color-surface-muted)]" />
          <div className="h-44 rounded-2xl bg-[var(--color-surface-muted)]" />
        </div>
      </div>
    );
  }

  return (
    <div className="mx-auto max-w-5xl space-y-6 py-4">
      {/* Header */}
      <div className="flex flex-col gap-2 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <div className="flex items-center gap-2">
            <span className="inline-flex h-8 w-8 items-center justify-center rounded-lg bg-red-600 text-white font-bold text-xs shadow-sm">
              MUFG
            </span>
            <h1 className="text-2xl font-bold tracking-tight text-[var(--color-text-strong)]">
              三菱UFJ銀行（MUFG Direct）明細インポート
            </h1>
          </div>
          <p className="mt-1 text-sm text-[var(--color-text-muted)]">
            公式CSV明細を取り込み、高精度なハッシュ照合と自動振替・カテゴリ分類ルールで家計簿に反映します。
          </p>
        </div>
      </div>

      {error ? (
        <div className="rounded-xl border border-red-200 bg-red-50 p-4 text-sm text-red-700">
          {error}
        </div>
      ) : null}

      {/* Account Readiness Status Banner */}
      <Surface padding="lg" className="border-l-4 border-l-red-600 flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
        <div className="flex items-start gap-3">
          {setup?.ready ? (
            <CheckCircle2 className="h-5 w-5 text-emerald-600 shrink-0 mt-0.5" />
          ) : (
            <AlertCircle className="h-5 w-5 text-amber-600 shrink-0 mt-0.5" />
          )}
          <div>
            <h2 className="text-base font-semibold text-[var(--color-text-strong)]">
              {setup?.ready ? "MUFG 口座が設定されています" : "MUFG 口座の登録が必要です"}
            </h2>
            <p className="text-xs sm:text-sm text-[var(--color-text-muted)]">
              {setup?.ready
                ? `対象口座: ${setup.eligibleAccounts.map((a) => a.name).join(", ")} (${setup.eligibleAccounts.length} 口座)`
                : "口座設定で「三菱UFJ銀行」を選択した口座を作成するとインポートが利用できます。"}
            </p>
          </div>
        </div>
        {!setup?.ready ? (
          <Link
            href="/accounts?create=1&providerCode=101&type=bank&currency=JPY&name=三菱UFJ銀行"
            className="inline-flex h-9 items-center justify-center rounded-xl bg-[var(--color-primary-800)] px-4 text-xs sm:text-sm font-semibold text-white transition hover:bg-[var(--color-primary-900)]"
          >
            MUFG口座を作成
          </Link>
        ) : null}
      </Surface>

      {/* Primary Feature Cards */}
      <div className="grid gap-4 sm:grid-cols-2">
        <Surface variant="interactive" padding="lg" className="flex flex-col justify-between gap-4">
          <div className="space-y-2">
            <div className="inline-flex h-10 w-10 items-center justify-center rounded-xl bg-red-100 text-red-700">
              <FileSpreadsheet className="h-5 w-5" />
            </div>
            <h2 className="text-lg font-bold text-[var(--color-text-strong)]">明細 CSV インポート</h2>
            <p className="text-sm text-[var(--color-text-muted)]">
              MUFG Direct からダウンロードした CSV ファイルをドラッグ＆ドロップ。二重取込防止と差分プレビューで安全に取り込みます。
            </p>
          </div>
          <Link
            href="/banks/mufg/import"
            className="inline-flex h-10 items-center justify-center gap-2 rounded-xl bg-red-600 px-4 text-sm font-semibold text-white shadow-sm transition hover:bg-red-700"
          >
            CSVをインポートする <ArrowRight className="h-4 w-4" />
          </Link>
        </Surface>

        <Surface variant="interactive" padding="lg" className="flex flex-col justify-between gap-4">
          <div className="space-y-2">
            <div className="inline-flex h-10 w-10 items-center justify-center rounded-xl bg-[var(--color-primary-100)] text-[var(--color-primary-800)]">
              <Sliders className="h-5 w-5" />
            </div>
            <h2 className="text-lg font-bold text-[var(--color-text-strong)]">自動分類ルール & テンプレート</h2>
            <p className="text-sm text-[var(--color-text-muted)]">
              「給与振込」「Suicaチャージ」「PayPay振替」などのテンプレート適用や、摘要に応じたカテゴリ自動付与ルールを管理します。
            </p>
          </div>
          <Link
            href="/banks/mufg/rules"
            className="inline-flex h-10 items-center justify-center gap-2 rounded-xl border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-4 text-sm font-semibold text-[var(--color-text-strong)] shadow-sm transition hover:bg-[var(--color-surface-muted)]"
          >
            ルールを設定する <ArrowRight className="h-4 w-4" />
          </Link>
        </Surface>
      </div>

      {/* Built-in Templates Preview */}
      {setup?.availableTemplates && setup.availableTemplates.length > 0 ? (
        <Surface padding="lg" className="space-y-4">
          <div className="flex items-center gap-2">
            <Sparkles className="h-4 w-4 text-amber-500" />
            <h2 className="text-base font-bold text-[var(--color-text-strong)]">
              すぐ使えるビルトイン・テンプレート
            </h2>
          </div>
          <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
            {setup.availableTemplates.map((tmpl) => (
              <div
                key={tmpl.key}
                className="rounded-xl border border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)]/40 p-3.5 space-y-1.5"
              >
                <div className="flex items-center justify-between">
                  <span className="text-xs font-bold text-[var(--color-text-strong)]">{tmpl.name}</span>
                  <span className="rounded bg-[var(--color-surface-default)] px-1.5 py-0.5 text-[10px] font-semibold text-[var(--color-text-muted)] border">
                    {tmpl.actionKind === "transfer_target" ? "口座振替" : "カテゴリ分類"}
                  </span>
                </div>
                <p className="text-xs text-[var(--color-text-muted)] line-clamp-2">{tmpl.description}</p>
              </div>
            ))}
          </div>
        </Surface>
      ) : null}
    </div>
  );
}
