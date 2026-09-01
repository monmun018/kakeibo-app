"use client";

import React, { useEffect, useMemo, useState } from "react";
import Link from "next/link";
import {
  ArrowLeft,
  Plus,
  Trash2,
  Sparkles,
  CheckCircle,
  Sliders,
  AlertCircle,
  ToggleLeft,
  ToggleRight,
} from "lucide-react";
import { Surface } from "../../components/ui/surface";
import { Button } from "../../components/ui/button";
import {
  listMufgRules,
  createMufgRule,
  updateMufgRule,
  deleteMufgRule,
  listMufgTemplates,
  enableMufgTemplate,
} from "./api";
import type { BankImportRule, BankImportRuleTemplate } from "./model";
import { listCategories, type Category } from "../categories";
import { listAccounts, type Account } from "../accounts";

export function MufgRulesScreen() {
  const [rules, setRules] = useState<BankImportRule[]>([]);
  const [templates, setTemplates] = useState<BankImportRuleTemplate[]>([]);
  const [categories, setCategories] = useState<Category[]>([]);
  const [accounts, setAccounts] = useState<Account[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  // New Rule Modal
  const [showModal, setShowModal] = useState(false);
  const [newRuleName, setNewRuleName] = useState("");
  const [field, setField] = useState<"details" | "summary">("details");
  const [operator, setOperator] = useState<"contains" | "equals" | "startsWith">("contains");
  const [value, setValue] = useState("");
  const [actionKind, setActionKind] = useState<"category" | "transfer_target">("category");
  const [selectedSourceAccountId, setSelectedSourceAccountId] = useState<string>("");
  const [selectedCategoryId, setSelectedCategoryId] = useState<string>("");
  const [selectedTargetAccountId, setSelectedTargetAccountId] = useState<string>("");
  const [creating, setCreating] = useState(false);

  const loadData = async () => {
    try {
      setLoading(true);
      const [r, t, c, a] = await Promise.all([
        listMufgRules(),
        listMufgTemplates(),
        listCategories().catch(() => []),
        listAccounts().catch(() => []),
      ]);
      setRules(r);
      setTemplates(t);
      setCategories(c);
      setAccounts(a);
      const firstMufgAccount = a.find((account) => account.providerCode === 101);
      if (firstMufgAccount) setSelectedSourceAccountId(firstMufgAccount.id);
      if (c.length > 0) setSelectedCategoryId(c[0].id);
      if (a.length > 0) setSelectedTargetAccountId(a[0].id);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to load rules");
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    loadData();
  }, []);

  const mufgSourceAccounts = useMemo(
    () => accounts.filter((account) => account.providerCode === 101),
    [accounts],
  );
  const selectedSourceAccount = mufgSourceAccounts.find(
    (account) => account.id === selectedSourceAccountId,
  );
  const transferTargetAccounts = useMemo(
    () =>
      selectedSourceAccount
        ? accounts.filter(
            (account) =>
              account.id !== selectedSourceAccount.id && account.currency === selectedSourceAccount.currency,
          )
        : [],
    [accounts, selectedSourceAccount],
  );

  useEffect(() => {
    if (!selectedSourceAccountId && mufgSourceAccounts.length > 0) {
      setSelectedSourceAccountId(mufgSourceAccounts[0].id);
      return;
    }
    if (
      selectedTargetAccountId &&
      !transferTargetAccounts.some((account) => account.id === selectedTargetAccountId)
    ) {
      setSelectedTargetAccountId(transferTargetAccounts[0]?.id ?? "");
    }
  }, [mufgSourceAccounts, selectedSourceAccountId, selectedTargetAccountId, transferTargetAccounts]);

  const handleToggleRule = async (rule: BankImportRule) => {
    try {
      const updated = await updateMufgRule(rule.id, { enabled: !rule.enabled });
      setRules(rules.map((r) => (r.id === rule.id ? updated : r)));
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to toggle rule");
    }
  };

  const handleDeleteRule = async (ruleId: string) => {
    try {
      await deleteMufgRule(ruleId);
      setRules(rules.filter((r) => r.id !== ruleId));
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to delete rule");
    }
  };

  const handleEnableTemplate = async (templateKey: string) => {
    try {
      const created = await enableMufgTemplate(templateKey);
      setRules([...rules, created]);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to apply template");
    }
  };

  const handleOpenModal = () => {
    if (!selectedSourceAccountId && mufgSourceAccounts.length > 0) {
      setSelectedSourceAccountId(mufgSourceAccounts[0].id);
    }
    if (categories.length > 0 && !selectedCategoryId) {
      setSelectedCategoryId(categories[0].id);
    }
    if (transferTargetAccounts.length > 0 && !selectedTargetAccountId) {
      setSelectedTargetAccountId(transferTargetAccounts[0].id);
    }
    setShowModal(true);
  };

  const handleCreateRule = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!newRuleName.trim() || !value.trim()) return;
    if (actionKind === "category" && !selectedCategoryId) {
      setError("提案カテゴリを選択してください");
      return;
    }
    if (actionKind === "transfer_target" && !selectedSourceAccountId) {
      setError("対象MUFG口座を選択してください");
      return;
    }
    if (actionKind === "transfer_target" && !selectedTargetAccountId) {
      setError("振替先口座を選択してください");
      return;
    }
    setCreating(true);
    setError(null);
    try {
      const created = await createMufgRule({
        name: newRuleName.trim(),
        priority: 100,
        ...(actionKind === "transfer_target" ? { sourceAccountId: selectedSourceAccountId } : {}),
        condition: {
          field,
          operator,
          value: value.trim(),
        },
        actionKind,
        suggestedCategoryId: actionKind === "category" ? selectedCategoryId : null,
        suggestedTargetAccountId: actionKind === "transfer_target" ? selectedTargetAccountId : null,
        applicationMode: "auto",
      });
      setRules([created, ...rules]);
      setShowModal(false);
      setNewRuleName("");
      setValue("");
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to create rule");
    } finally {
      setCreating(false);
    }
  };

  return (
    <div className="mx-auto max-w-5xl space-y-6 py-4">
      {/* Header */}
      <div className="flex items-center justify-between">
        <div className="flex items-center gap-3">
          <Link
            href="/banks/mufg"
            className="inline-flex h-9 w-9 items-center justify-center rounded-xl border border-[var(--color-border-default)] bg-[var(--color-surface-default)] text-[var(--color-text-muted)] hover:text-[var(--color-text-strong)]"
          >
            <ArrowLeft className="h-4 w-4" />
          </Link>
          <div>
            <h1 className="text-xl font-bold text-[var(--color-text-strong)]">MUFG インポートルール管理</h1>
            <p className="text-xs text-[var(--color-text-muted)]">
              明細取込時に適用される分類・振替ルールを設定します
            </p>
          </div>
        </div>

        <Button variant="primary" onClick={handleOpenModal} className="flex items-center gap-1.5">
          <Plus className="h-4 w-4" /> ルールを追加
        </Button>
      </div>

      {error ? (
        <div className="rounded-xl border border-red-200 bg-red-50 p-4 text-sm text-red-700 flex items-start gap-2">
          <AlertCircle className="h-5 w-5 shrink-0 mt-0.5" />
          <span>{error}</span>
        </div>
      ) : null}

      {/* Built-in Templates Section */}
      {templates.length > 0 ? (
        <Surface padding="lg" className="space-y-4 border-l-4 border-l-amber-500">
          <div className="flex items-center gap-2">
            <Sparkles className="h-4 w-4 text-amber-500" />
            <h2 className="text-sm font-bold text-[var(--color-text-strong)]">ビルトイン・テンプレート</h2>
          </div>
          <p className="text-xs text-[var(--color-text-muted)]">
            よく使われる取引パターンのルールをワンクリックで追加できます。
          </p>

          <div className="grid gap-3 sm:grid-cols-2">
            {templates.map((tmpl) => {
              const alreadyApplied = rules.some((r) => r.name === tmpl.name);
              return (
                <div
                  key={tmpl.key}
                  className="rounded-xl border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] p-3.5 flex items-center justify-between gap-3 shadow-xs"
                >
                  <div className="min-w-0 flex-1">
                    <div className="flex items-center gap-2">
                      <h3 className="text-xs font-bold text-[var(--color-text-strong)] truncate">
                        {tmpl.name}
                      </h3>
                      <span className="rounded bg-[var(--color-surface-muted)] px-1.5 py-0.5 text-[9px] font-semibold text-[var(--color-text-muted)] border">
                        {tmpl.actionKind === "transfer_target" ? "口座振替" : "カテゴリ"}
                      </span>
                    </div>
                    <p className="mt-0.5 text-[11px] text-[var(--color-text-muted)] line-clamp-1">
                      {tmpl.description}
                    </p>
                  </div>
                  <Button
                    variant={alreadyApplied ? "secondary" : "primary"}
                    size="sm"
                    disabled={alreadyApplied}
                    onClick={() => handleEnableTemplate(tmpl.key)}
                    className="shrink-0 text-xs"
                  >
                    {alreadyApplied ? "適用済み" : "追加"}
                  </Button>
                </div>
              );
            })}
          </div>
        </Surface>
      ) : null}

      {/* Rules List */}
      <Surface padding="none" className="overflow-hidden">
        <div className="border-b border-[var(--color-border-subtle)] p-4 flex items-center justify-between">
          <h2 className="text-sm font-bold text-[var(--color-text-strong)]">
            設定済みルール ({rules.length})
          </h2>
        </div>

        {rules.length === 0 ? (
          <div className="p-8 text-center text-xs text-[var(--color-text-muted)]">
            まだルールが設定されていません。上のテンプレートから追加するか、新規作成してください。
          </div>
        ) : (
          <div className="divide-y divide-[var(--color-border-subtle)]">
            {rules.map((rule) => {
              const targetCategory = categories.find((c) => c.id === rule.suggestedCategoryId);
              const targetAccount = accounts.find((a) => a.id === rule.suggestedTargetAccountId);
              return (
                <div
                  key={rule.id}
                  className="p-4 flex items-center justify-between gap-4 transition hover:bg-[var(--color-surface-muted)]/20"
                >
                  <div className="flex items-start gap-3 min-w-0">
                    <button
                      type="button"
                      onClick={() => handleToggleRule(rule)}
                      className="mt-0.5 text-[var(--color-text-muted)] hover:text-[var(--color-text-strong)]"
                      aria-label="Toggle rule"
                    >
                      {rule.enabled ? (
                        <ToggleRight className="h-6 w-6 text-emerald-600" />
                      ) : (
                        <ToggleLeft className="h-6 w-6 text-gray-400" />
                      )}
                    </button>

                    <div className="min-w-0 space-y-1">
                      <div className="flex items-center gap-2">
                        <span
                          className={`text-sm font-bold ${rule.enabled ? "text-[var(--color-text-strong)]" : "text-[var(--color-text-muted)] line-through"}`}
                        >
                          {rule.name}
                        </span>
                        <span className="rounded bg-[var(--color-surface-muted)] px-1.5 py-0.5 text-[10px] font-semibold text-[var(--color-text-muted)]">
                          優先度: {rule.priority}
                        </span>
                      </div>
                      <div className="flex flex-wrap items-center gap-2 text-xs text-[var(--color-text-muted)]">
                        <span className="font-mono bg-[var(--color-surface-muted)] px-1.5 py-0.5 rounded text-[11px]">
                          {rule.condition?.field ?? "details"} {rule.condition?.operator ?? "contains"} "
                          {rule.condition?.value ?? ""}"
                        </span>
                        <span>➔</span>
                        <span className="font-semibold text-[var(--color-text-strong)]">
                          {rule.actionKind === "transfer_target"
                            ? `口座振替 ${targetAccount ? `(${targetAccount.name})` : rule.suggestedTargetAccountId ? `(${rule.suggestedTargetAccountId})` : ""}`
                            : `カテゴリ自動提案 ${targetCategory ? `(${targetCategory.name})` : rule.suggestedCategoryId ? `(${rule.suggestedCategoryId})` : ""}`}
                        </span>
                      </div>
                    </div>
                  </div>

                  <button
                    type="button"
                    onClick={() => handleDeleteRule(rule.id)}
                    className="rounded-lg p-2 text-[var(--color-text-muted)] hover:text-red-600 hover:bg-red-50 transition"
                    aria-label="Delete rule"
                  >
                    <Trash2 className="h-4 w-4" />
                  </button>
                </div>
              );
            })}
          </div>
        )}
      </Surface>

      {/* New Rule Modal */}
      {showModal ? (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/40 p-4">
          <Surface padding="lg" className="w-full max-w-md space-y-4 shadow-xl">
            <h2 className="text-base font-bold text-[var(--color-text-strong)]">新規インポートルール</h2>
            <form onSubmit={handleCreateRule} className="space-y-4 text-xs">
              <div className="space-y-1">
                <label htmlFor="mufg-new-rule-name" className="font-bold text-[var(--color-text-strong)]">
                  ルール名
                </label>
                <input
                  id="mufg-new-rule-name"
                  type="text"
                  placeholder="例: Suicaチャージ"
                  value={newRuleName}
                  onChange={(e) => setNewRuleName(e.target.value)}
                  required
                  className="w-full rounded-xl border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 py-2 text-sm text-[var(--color-text-strong)]"
                />
              </div>

              <div className="grid grid-cols-2 gap-2">
                <div className="space-y-1">
                  <label htmlFor="mufg-rule-field" className="font-bold text-[var(--color-text-strong)]">
                    対象フィールド
                  </label>
                  <select
                    id="mufg-rule-field"
                    value={field}
                    onChange={(e) => setField(e.target.value as any)}
                    className="w-full rounded-xl border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 py-2 text-sm text-[var(--color-text-strong)]"
                  >
                    <option value="details">摘要内容 (details)</option>
                    <option value="summary">摘要 (summary)</option>
                  </select>
                </div>

                <div className="space-y-1">
                  <label htmlFor="mufg-rule-operator" className="font-bold text-[var(--color-text-strong)]">
                    判定条件
                  </label>
                  <select
                    id="mufg-rule-operator"
                    value={operator}
                    onChange={(e) => setOperator(e.target.value as any)}
                    className="w-full rounded-xl border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 py-2 text-sm text-[var(--color-text-strong)]"
                  >
                    <option value="contains">を含む (contains)</option>
                    <option value="equals">と完全一致 (equals)</option>
                    <option value="startsWith">で始まる (startsWith)</option>
                  </select>
                </div>
              </div>

              <div className="space-y-1">
                <label htmlFor="mufg-rule-value" className="font-bold text-[var(--color-text-strong)]">
                  マッチ文字列
                </label>
                <input
                  id="mufg-rule-value"
                  type="text"
                  placeholder="例: スイカ"
                  value={value}
                  onChange={(e) => setValue(e.target.value)}
                  required
                  className="w-full rounded-xl border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 py-2 text-sm text-[var(--color-text-strong)]"
                />
              </div>

              <div className="space-y-1">
                <label htmlFor="mufg-rule-action-kind" className="font-bold text-[var(--color-text-strong)]">
                  アクション種別
                </label>
                <select
                  id="mufg-rule-action-kind"
                  value={actionKind}
                  onChange={(e) => setActionKind(e.target.value as any)}
                  className="w-full rounded-xl border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 py-2 text-sm text-[var(--color-text-strong)]"
                >
                  <option value="category">カテゴリ自動提案</option>
                  <option value="transfer_target">振替口座の指定</option>
                </select>
              </div>

              {actionKind === "category" ? (
                <div className="space-y-1">
                  <label
                    htmlFor="mufg-rule-suggested-category"
                    className="font-bold text-[var(--color-text-strong)]"
                  >
                    提案カテゴリ
                  </label>
                  <select
                    id="mufg-rule-suggested-category"
                    aria-label="提案カテゴリ"
                    value={selectedCategoryId}
                    onChange={(e) => setSelectedCategoryId(e.target.value)}
                    required
                    className="w-full rounded-xl border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 py-2 text-sm text-[var(--color-text-strong)]"
                  >
                    <option value="" disabled>
                      カテゴリを選択してください
                    </option>
                    {categories.map((cat) => (
                      <option key={cat.id} value={cat.id}>
                        {cat.name} ({cat.type === "expense" ? "支出" : "収入"})
                      </option>
                    ))}
                  </select>
                </div>
              ) : (
                <div className="space-y-3">
                  <div className="space-y-1">
                    <label
                      htmlFor="mufg-rule-source-account"
                      className="font-bold text-[var(--color-text-strong)]"
                    >
                      対象MUFG口座
                    </label>
                    <select
                      id="mufg-rule-source-account"
                      aria-label="対象MUFG口座"
                      value={selectedSourceAccountId}
                      onChange={(e) => {
                        const sourceId = e.target.value;
                        setSelectedSourceAccountId(sourceId);
                        const source = mufgSourceAccounts.find((account) => account.id === sourceId);
                        const firstTarget = source
                          ? accounts.find(
                              (account) =>
                                account.id !== source.id && account.currency === source.currency,
                            )
                          : undefined;
                        setSelectedTargetAccountId(firstTarget?.id ?? "");
                      }}
                      required
                      className="w-full rounded-xl border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 py-2 text-sm text-[var(--color-text-strong)]"
                    >
                      <option value="" disabled>
                        MUFG口座を選択してください
                      </option>
                      {mufgSourceAccounts.map((account) => (
                        <option key={account.id} value={account.id}>
                          {account.name} ({account.currency})
                        </option>
                      ))}
                    </select>
                  </div>

                  <div className="space-y-1">
                    <label
                      htmlFor="mufg-rule-suggested-target-account"
                      className="font-bold text-[var(--color-text-strong)]"
                    >
                      振替先口座
                    </label>
                    <select
                      id="mufg-rule-suggested-target-account"
                      aria-label="振替先口座"
                      value={selectedTargetAccountId}
                      onChange={(e) => setSelectedTargetAccountId(e.target.value)}
                      required
                      className="w-full rounded-xl border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 py-2 text-sm text-[var(--color-text-strong)]"
                    >
                      <option value="" disabled>
                        振替先口座を選択してください
                      </option>
                      {transferTargetAccounts.map((account) => (
                        <option key={account.id} value={account.id}>
                          {account.name} ({account.currency})
                        </option>
                      ))}
                    </select>
                  </div>
                </div>
              )}

              <div className="flex items-center justify-end gap-2 pt-2">
                <Button type="button" variant="secondary" onClick={() => setShowModal(false)}>
                  キャンセル
                </Button>
                <Button type="submit" variant="primary" loading={creating}>
                  作成する
                </Button>
              </div>
            </form>
          </Surface>
        </div>
      ) : null}
    </div>
  );
}
