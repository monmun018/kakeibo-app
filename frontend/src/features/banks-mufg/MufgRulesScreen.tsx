"use client";

import { useI18n } from "../../components/i18n-provider";
import { Badge } from "../../components/ui/badge";
import { DialogTitle } from "@headlessui/react";
import { DialogShell } from "../../components/ui/dialog-shell";
import React, { useCallback, useMemo, useState, useSyncExternalStore } from "react";
import Link from "next/link";
import { ArrowLeft, Plus, Trash2, AlertCircle, ToggleLeft, ToggleRight } from "lucide-react";
import { Surface } from "../../components/ui/surface";
import { SelectField, TextField } from "../../components/ui/field";
import { Button, buttonClassName } from "../../components/ui/button";
import { usePageHeader } from "../../hooks/use-page-header";
import { listMufgRules, createMufgRule, updateMufgRule, deleteMufgRule } from "./api";
import type { BankImportRule } from "./model";
import { listCategories, type Category } from "../categories";
import { listAccounts, type Account } from "../accounts";

export function MufgRulesScreen() {
  const { t } = useI18n();
  const [formError, setFormError] = useState<string | null>(null);
  const [rules, setRules] = useState<BankImportRule[]>([]);
  const [categories, setCategories] = useState<Category[]>([]);
  const [accounts, setAccounts] = useState<Account[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  usePageHeader({
    title: t("mufgRules.title"),
    controls: (
      <Link href="/banks" className={buttonClassName({ variant: "ghost", size: "lg" })}>
        <ArrowLeft className="h-3.5 w-3.5" />
        <span>{t("mufgRules.banks")}</span>
      </Link>
    ),
  });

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

  const loadData = useCallback(async () => {
    try {
      setLoading(true);
      const [r, c, a] = await Promise.all([
        listMufgRules(),
        listCategories().catch(() => []),
        listAccounts().catch(() => []),
      ]);
      setRules(r);
      setCategories(c);
      setAccounts(a);
      const firstMufgAccount = a.find((account) => account.providerCode === 101);
      if (firstMufgAccount) setSelectedSourceAccountId(firstMufgAccount.id);
      if (c.length > 0) setSelectedCategoryId(c[0].id);
      if (a.length > 0) setSelectedTargetAccountId(a[0].id);
    } catch (err) {
      setError(err instanceof Error ? err.message : t("mufgRules.loadError"));
    } finally {
      setLoading(false);
    }
  }, [t]);

  const subscribeInitLoad = useCallback(
    (onStoreChange: () => void) => {
      void onStoreChange;
      void loadData();
      return () => {};
    },
    [loadData],
  );
  useSyncExternalStore(
    subscribeInitLoad,
    () => null,
    () => null,
  );

  const mufgSourceAccounts = useMemo(
    () => accounts.filter((account) => account.providerCode === 101),
    [accounts],
  );
  const selectedSourceAccount = mufgSourceAccounts.find((account) => account.id === selectedSourceAccountId);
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

  if (!selectedSourceAccountId && mufgSourceAccounts.length > 0) {
    setSelectedSourceAccountId(mufgSourceAccounts[0].id);
  } else if (
    selectedTargetAccountId &&
    !transferTargetAccounts.some((account) => account.id === selectedTargetAccountId)
  ) {
    setSelectedTargetAccountId(transferTargetAccounts[0]?.id ?? "");
  }

  const handleToggleRule = async (rule: BankImportRule) => {
    try {
      const updated = await updateMufgRule(rule.id, { enabled: !rule.enabled });
      setRules(rules.map((r) => (r.id === rule.id ? updated : r)));
    } catch (err) {
      setError(err instanceof Error ? err.message : t("mufgRules.toggleError"));
    }
  };

  const handleDeleteRule = async (ruleId: string) => {
    try {
      await deleteMufgRule(ruleId);
      setRules(rules.filter((r) => r.id !== ruleId));
    } catch (err) {
      setError(err instanceof Error ? err.message : t("mufgRules.deleteError"));
    }
  };

  const handleOpenModal = () => {
    setFormError(null);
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
      setFormError(t("mufgRules.chooseCategory"));
      return;
    }
    if (actionKind === "transfer_target" && !selectedSourceAccountId) {
      setFormError(t("mufgRules.chooseSource"));
      return;
    }
    if (actionKind === "transfer_target" && !selectedTargetAccountId) {
      setFormError(t("mufgRules.chooseTarget"));
      return;
    }
    setCreating(true);
    setFormError(null);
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
      setFormError(err instanceof Error ? err.message : t("mufgRules.createError"));
    } finally {
      setCreating(false);
    }
  };

  return (
    <div className="mx-auto max-w-5xl space-y-6 py-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <p className="text-sm leading-relaxed text-[var(--color-text-muted)]">{t("mufgRules.description")}</p>

        <Button disabled={loading} variant="primary" onClick={handleOpenModal}>
          <Plus className="h-4 w-4" /> {t("mufgRules.add")}
        </Button>
      </div>

      {error ? (
        <div className="rounded-xl border border-[var(--color-error-200)] bg-[var(--color-error-50)] p-4 text-sm text-[var(--color-error-800)] flex items-start gap-2">
          <AlertCircle className="h-5 w-5 shrink-0 mt-0.5" />
          <span>{error}</span>
        </div>
      ) : null}

      {/* Rules List */}
      <Surface padding="none" className="overflow-hidden">
        <div className="border-b border-[var(--color-border-subtle)] p-4 flex items-center justify-between">
          <h2 className="text-sm font-bold text-[var(--color-text-strong)]">
            {t("mufgRules.list")} ({rules.length})
          </h2>
        </div>

        {rules.length === 0 ? (
          <div className="p-8 text-center text-xs text-[var(--color-text-muted)]">{t("mufgRules.empty")}</div>
        ) : (
          <div className="divide-y divide-[var(--color-border-subtle)]">
            {rules.map((rule) => {
              const targetCategory = categories.find((c) => c.id === rule.suggestedCategoryId);
              const targetAccount = accounts.find((a) => a.id === rule.suggestedTargetAccountId);
              return (
                <div
                  key={rule.id}
                  className="p-4 flex items-center justify-between gap-4 [overflow-wrap:anywhere] transition hover:bg-[var(--color-surface-muted)]/20"
                >
                  <div className="flex items-start gap-3 min-w-0">
                    <Button
                      size="sm"
                      variant="ghost"
                      type="button"
                      onClick={() => handleToggleRule(rule)}
                      className="w-9 px-0"
                      aria-pressed={rule.enabled}
                      aria-label={t("mufgRules.toggle")}
                    >
                      {rule.enabled ? (
                        <ToggleRight className="h-6 w-6 text-[var(--color-success-700)]" />
                      ) : (
                        <ToggleLeft className="h-6 w-6 text-[var(--color-text-muted)]" />
                      )}
                    </Button>

                    <div className="min-w-0 space-y-1">
                      <div className="flex flex-wrap items-center gap-2">
                        <span
                          className={`text-sm font-bold ${rule.enabled ? "text-[var(--color-text-strong)]" : "text-[var(--color-text-muted)] line-through"}`}
                        >
                          {rule.name}
                        </span>
                        <Badge compact>
                          {t("mufgRules.priority")}: {rule.priority}
                        </Badge>
                      </div>
                      <div className="flex flex-wrap items-center gap-2 text-xs text-[var(--color-text-muted)]">
                        <span className="font-mono bg-[var(--color-surface-muted)] px-1.5 py-0.5 rounded text-[11px]">
                          {rule.condition?.field ?? "details"} {rule.condition?.operator ?? "contains"}{" "}
                          &ldquo;
                          {rule.condition?.value ?? ""}&rdquo;
                        </span>
                        <span>➔</span>
                        <span className="font-semibold text-[var(--color-text-strong)]">
                          {rule.actionKind === "transfer_target"
                            ? `${t("mufgRules.transfer")} ${targetAccount ? `(${targetAccount.name})` : rule.suggestedTargetAccountId ? `(${rule.suggestedTargetAccountId})` : ""}`
                            : `${t("mufgRules.categoryAction")} ${targetCategory ? `(${targetCategory.name})` : rule.suggestedCategoryId ? `(${rule.suggestedCategoryId})` : ""}`}
                        </span>
                      </div>
                    </div>
                  </div>

                  <Button
                    size="sm"
                    variant="ghost"
                    type="button"
                    onClick={() => handleDeleteRule(rule.id)}
                    className="w-9 px-0 hover:text-[var(--color-error-700)] hover:bg-[var(--color-error-50)]"
                    aria-label={t("mufgRules.delete")}
                  >
                    <Trash2 className="h-4 w-4" />
                  </Button>
                </div>
              );
            })}
          </div>
        )}
      </Surface>

      {/* New Rule Modal */}
      <DialogShell
        open={showModal}
        onClose={() => {
          if (!creating) setShowModal(false);
        }}
        panelClassName="p-6 space-y-4"
      >
        <DialogTitle className="headline-sm text-[var(--color-text-strong)]">
          {t("mufgRules.createTitle")}
        </DialogTitle>
        <form onSubmit={handleCreateRule} className="space-y-4 text-xs">
          <div className="space-y-1">
            <label htmlFor="mufg-new-rule-name" className="font-bold text-[var(--color-text-strong)]">
              {t("mufgRules.name")}
            </label>
            <TextField
              data-autofocus
              id="mufg-new-rule-name"
              type="text"
              placeholder={t("mufgRules.example")}
              value={newRuleName}
              onChange={(e) => setNewRuleName(e.target.value)}
              required
              className="h-11 py-2"
            />
          </div>

          <div className="grid gap-2 sm:grid-cols-2">
            <div className="space-y-1">
              <label htmlFor="mufg-rule-field" className="font-bold text-[var(--color-text-strong)]">
                {t("mufgRules.field")}
              </label>
              <SelectField
                id="mufg-rule-field"
                size="md"
                value={field}
                onChange={(e) => setField(e.target.value as typeof field)}
              >
                <option value="details">{t("mufgRules.details")}</option>
                <option value="summary">{t("mufgRules.summary")}</option>
              </SelectField>
            </div>

            <div className="space-y-1">
              <label htmlFor="mufg-rule-operator" className="font-bold text-[var(--color-text-strong)]">
                {t("mufgRules.operator")}
              </label>
              <SelectField
                id="mufg-rule-operator"
                size="md"
                value={operator}
                onChange={(e) => setOperator(e.target.value as typeof operator)}
              >
                <option value="contains">{t("mufgRules.contains")}</option>
                <option value="equals">{t("mufgRules.equals")}</option>
                <option value="startsWith">{t("mufgRules.startsWith")}</option>
              </SelectField>
            </div>
          </div>

          <div className="space-y-1">
            <label htmlFor="mufg-rule-value" className="font-bold text-[var(--color-text-strong)]">
              {t("mufgRules.match")}
            </label>
            <TextField
              id="mufg-rule-value"
              type="text"
              placeholder={t("mufgRules.sample")}
              value={value}
              onChange={(e) => setValue(e.target.value)}
              required
              className="h-11 py-2"
            />
          </div>

          <div className="space-y-1">
            <label htmlFor="mufg-rule-action-kind" className="font-bold text-[var(--color-text-strong)]">
              {t("mufgRules.action")}
            </label>
            <SelectField
              id="mufg-rule-action-kind"
              size="md"
              value={actionKind}
              onChange={(e) => setActionKind(e.target.value as typeof actionKind)}
            >
              <option value="category">{t("mufgRules.categoryAction")}</option>
              <option value="transfer_target">{t("mufgRules.transferAction")}</option>
            </SelectField>
          </div>

          {actionKind === "category" ? (
            <div className="space-y-1">
              <label
                htmlFor="mufg-rule-suggested-category"
                className="font-bold text-[var(--color-text-strong)]"
              >
                {t("mufgRules.category")}
              </label>
              <SelectField
                id="mufg-rule-suggested-category"
                size="md"
                aria-label={t("mufgRules.category")}
                value={selectedCategoryId}
                onChange={(e) => setSelectedCategoryId(e.target.value)}
                required
              >
                <option value="" disabled>
                  {t("mufgRules.chooseCategory")}
                </option>
                {categories.map((cat) => (
                  <option key={cat.id} value={cat.id}>
                    {cat.name} ({cat.type === "expense" ? t("mufgRules.expense") : t("mufgRules.income")})
                  </option>
                ))}
              </SelectField>
            </div>
          ) : (
            <div className="space-y-3">
              <div className="space-y-1">
                <label
                  htmlFor="mufg-rule-source-account"
                  className="font-bold text-[var(--color-text-strong)]"
                >
                  {t("mufgRules.source")}
                </label>
                <SelectField
                  id="mufg-rule-source-account"
                  size="md"
                  aria-label={t("mufgRules.source")}
                  value={selectedSourceAccountId}
                  onChange={(e) => {
                    const sourceId = e.target.value;
                    setSelectedSourceAccountId(sourceId);
                    const source = mufgSourceAccounts.find((account) => account.id === sourceId);
                    const firstTarget = source
                      ? accounts.find(
                          (account) => account.id !== source.id && account.currency === source.currency,
                        )
                      : undefined;
                    setSelectedTargetAccountId(firstTarget?.id ?? "");
                  }}
                  required
                >
                  <option value="" disabled>
                    {t("mufgRules.chooseSource")}
                  </option>
                  {mufgSourceAccounts.map((account) => (
                    <option key={account.id} value={account.id}>
                      {account.name} ({account.currency})
                    </option>
                  ))}
                </SelectField>
              </div>

              <div className="space-y-1">
                <label
                  htmlFor="mufg-rule-suggested-target-account"
                  className="font-bold text-[var(--color-text-strong)]"
                >
                  {t("mufgRules.target")}
                </label>
                <SelectField
                  id="mufg-rule-suggested-target-account"
                  size="md"
                  aria-label={t("mufgRules.target")}
                  value={selectedTargetAccountId}
                  onChange={(e) => setSelectedTargetAccountId(e.target.value)}
                  required
                >
                  <option value="" disabled>
                    {t("mufgRules.chooseTarget")}
                  </option>
                  {transferTargetAccounts.map((account) => (
                    <option key={account.id} value={account.id}>
                      {account.name} ({account.currency})
                    </option>
                  ))}
                </SelectField>
              </div>
            </div>
          )}

          {formError && (
            <p role="alert" className="body-sm text-[var(--color-error-800)]">
              {formError}
            </p>
          )}
          <div className="flex flex-wrap items-center justify-end gap-2 pt-2">
            <Button type="button" variant="secondary" disabled={creating} onClick={() => setShowModal(false)}>
              {t("mufgRules.cancel")}
            </Button>
            <Button type="submit" variant="primary" loading={creating}>
              {t("mufgRules.create")}
            </Button>
          </div>
        </form>
      </DialogShell>
    </div>
  );
}
