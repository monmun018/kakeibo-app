"use client";

import React, { Fragment, useState } from "react";
import { Dialog, Transition } from "@headlessui/react";
import { Landmark, X, AlertCircle } from "lucide-react";
import { Button } from "../../components/ui/button";
import { useNotification } from "../../components/notification-provider";
import { createAccount } from "../accounts";

export interface BankProviderOption {
  code: number;
  label: string;
  shortLabel: string;
  defaultName: string;
  supported: boolean;
  badge: string;
  color: string;
}

export const BANK_PROVIDERS: BankProviderOption[] = [
  {
    code: 101,
    label: "三菱UFJ銀行",
    shortLabel: "MUFG",
    defaultName: "三菱UFJ銀行 普通預金",
    supported: true,
    badge: "CSV取込対応",
    color: "#ef4444",
  },
  {
    code: 102,
    label: "三井住友銀行",
    shortLabel: "SMBC",
    defaultName: "三井住友銀行 普通預金",
    supported: false,
    badge: "順次対応予定",
    color: "#10b981",
  },
  {
    code: 103,
    label: "みずほ銀行",
    shortLabel: "Mizuho",
    defaultName: "みずほ銀行 普通預金",
    supported: false,
    badge: "順次対応予定",
    color: "#3b82f6",
  },
];

const NAME_PRESETS = ["普通預金", "給与口座", "生活費口座", "貯蓄口座"] as const;

export interface AddBankAccountDialogProps {
  open: boolean;
  onClose: () => void;
  onCreated: (accountName: string) => void;
}

function useSafeNotification() {
  try {
    return useNotification();
  } catch {
    return {
      success: () => {},
      error: () => {},
      warning: () => {},
      info: () => {},
      notify: () => {},
      close: () => {},
    };
  }
}

/**
 * In-place modal dialog for quickly adding a connected bank account
 * with provider presets and smart name suggestions.
 */
export function AddBankAccountDialog({ open, onClose, onCreated }: AddBankAccountDialogProps) {
  const notification = useSafeNotification();

  const [selectedProvider, setSelectedProvider] = useState<BankProviderOption>(BANK_PROVIDERS[0]);
  const [accountName, setAccountName] = useState<string>(BANK_PROVIDERS[0].defaultName);
  const [startingBalance, setStartingBalance] = useState<string>("0");
  const [submitting, setSubmitting] = useState<boolean>(false);
  const [error, setError] = useState<string | null>(null);

  const handleProviderSelect = (provider: BankProviderOption) => {
    setSelectedProvider(provider);
    // Suggest new default name if accountName matches any provider default or is empty
    const isPreviousDefault = BANK_PROVIDERS.some((p) => p.defaultName === accountName);
    if (!accountName.trim() || isPreviousDefault) {
      setAccountName(provider.defaultName);
    } else {
      // Keep user's custom suffix if possible
      const currentSuffix = accountName.split(" ").slice(1).join(" ") || "普通預金";
      setAccountName(`${provider.label} ${currentSuffix}`);
    }
  };

  const handlePresetClick = (preset: (typeof NAME_PRESETS)[number]) => {
    setAccountName(`${selectedProvider.label} ${preset}`);
  };

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!accountName.trim()) {
      setError("口座名を入力してください。");
      return;
    }

    setSubmitting(true);
    setError(null);

    try {
      // Step 1: Create bank account via backend BFF endpoint
      const created = await createAccount({
        name: accountName.trim(),
        type: "bank",
        currency: "JPY",
        startingBalance: Number(startingBalance) || 0,
        icon: "landmark",
        color: selectedProvider.color || "#ef4444",
        providerCode: selectedProvider.code,
      });

      // Step 2: Show transient success feedback
      notification.success(`口座「${created.name}」を登録しました`);

      // Step 3: Notify parent component to reload bank hub data
      onCreated(created.name);

      // Step 4: Close modal
      onClose();
    } catch (err) {
      const message = err instanceof Error ? err.message : "口座の登録に失敗しました。";
      setError(message);
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <Transition appear show={open} as={Fragment}>
      <Dialog as="div" className="relative z-50" onClose={submitting ? () => {} : onClose}>
        <Transition.Child
          as={Fragment}
          enter="ease-out duration-200"
          enterFrom="opacity-0"
          enterTo="opacity-100"
          leave="ease-in duration-150"
          leaveFrom="opacity-100"
          leaveTo="opacity-0"
        >
          <div
            className="fixed inset-0 bg-[color-mix(in_oklab,var(--color-neutral-900)_40%,transparent)] backdrop-blur-xs"
            aria-hidden="true"
          />
        </Transition.Child>

        <div className="fixed inset-0 overflow-y-auto">
          <div className="flex min-h-full items-center justify-center p-4">
            <Transition.Child
              as={Fragment}
              enter="ease-out duration-200"
              enterFrom="opacity-0 scale-95"
              enterTo="opacity-100 scale-100"
              leave="ease-in duration-150"
              leaveFrom="opacity-100 scale-100"
              leaveTo="opacity-0 scale-95"
            >
              <Dialog.Panel className="w-full max-w-lg rounded-2xl border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] p-6 shadow-xl transition-all">
                <div className="flex items-start justify-between gap-4">
                  <div>
                    <Dialog.Title className="text-lg font-bold text-[var(--color-text-strong)]">
                      銀行口座を連携・追加
                    </Dialog.Title>
                    <Dialog.Description className="mt-1 text-xs text-[var(--color-text-muted)]">
                      連携する銀行を選択すると、口座名や初期設定が自動入力されます。
                    </Dialog.Description>
                  </div>
                  <button
                    type="button"
                    onClick={onClose}
                    disabled={submitting}
                    aria-label="閉じる"
                    className="inline-flex h-9 w-9 items-center justify-center rounded-lg text-[var(--color-text-muted)] transition-colors hover:bg-[var(--color-surface-muted)] hover:text-[var(--color-text-strong)] focus-visible:outline-none focus-visible:ring-4 focus-visible:ring-[var(--focus-ring)] disabled:opacity-50"
                  >
                    <X className="h-5 w-5" />
                  </button>
                </div>

                <form className="mt-5 space-y-5" onSubmit={handleSubmit}>
                  {error && (
                    <div
                      role="alert"
                      className="flex items-center gap-2 rounded-xl border border-[var(--color-error-300)] bg-[var(--color-error-50)] p-3 text-xs text-[var(--color-error-700)] dark:border-[var(--color-error-800)] dark:bg-[var(--color-error-950)]/40 dark:text-[var(--color-error-300)]"
                    >
                      <AlertCircle className="h-4 w-4 shrink-0" />
                      <span>{error}</span>
                    </div>
                  )}

                  {/* Provider Selection */}
                  <div className="space-y-2">
                    <label className="text-xs font-semibold text-[var(--color-text-muted)]">
                      連携銀行（プロバイダー）
                    </label>
                    <div className="grid grid-cols-1 gap-2.5 sm:grid-cols-3">
                      {BANK_PROVIDERS.map((provider) => {
                        const isSelected = selectedProvider.code === provider.code;
                        return (
                          <button
                            key={provider.code}
                            type="button"
                            onClick={() => handleProviderSelect(provider)}
                            className={`flex flex-col items-start justify-between rounded-xl border p-3 text-left transition-all focus-visible:outline-none focus-visible:ring-4 focus-visible:ring-[var(--focus-ring)] ${
                              isSelected
                                ? "border-[var(--color-primary-800)] bg-[var(--color-surface-soft)] ring-2 ring-[var(--color-primary-800)] text-[var(--color-text-strong)]"
                                : "border-[var(--color-border-default)] bg-[var(--color-surface-default)] text-[var(--color-text-strong)] hover:border-[var(--color-border-strong)] hover:bg-[var(--color-surface-muted)]"
                            }`}
                          >
                            <div className="flex w-full items-center justify-between">
                              <Landmark
                                className={`h-4 w-4 ${
                                  isSelected ? "text-[var(--color-primary-800)]" : "text-[var(--color-text-muted)]"
                                }`}
                              />
                              <span
                                className={`rounded-full px-1.5 py-0.5 text-[10px] font-medium ${
                                  provider.supported
                                    ? "bg-emerald-100 text-emerald-800 dark:bg-emerald-950/60 dark:text-emerald-300"
                                    : "bg-[var(--color-surface-muted)] text-[var(--color-text-muted)]"
                                }`}
                              >
                                {provider.badge}
                              </span>
                            </div>
                            <div className="mt-2 min-w-0">
                              <p className="truncate text-xs font-bold text-[var(--color-text-strong)]">
                                {provider.label}
                              </p>
                              <p className="text-[11px] text-[var(--color-text-muted)]">
                                {provider.shortLabel}
                              </p>
                            </div>
                          </button>
                        );
                      })}
                    </div>
                    {!selectedProvider.supported && (
                      <p className="text-[11px] leading-relaxed text-[var(--color-text-muted)]">
                        ※ 現在、CSV明細インポートに対応しているのは三菱UFJ銀行のみです。{selectedProvider.label}の明細取込は順次対応予定です。
                      </p>
                    )}
                  </div>

                  {/* Account Name & Smart Presets */}
                  <div className="space-y-2">
                    <div className="flex items-center justify-between">
                      <label htmlFor="bank-account-name" className="text-xs font-semibold text-[var(--color-text-muted)]">
                        口座名 <span className="text-[var(--color-error-700)]">*</span>
                      </label>
                      <span className="text-[11px] text-[var(--color-text-muted)]">
                        ワンタップで名称変更
                      </span>
                    </div>
                    <input
                      id="bank-account-name"
                      type="text"
                      value={accountName}
                      onChange={(e) => setAccountName(e.target.value)}
                      placeholder="例: 三菱UFJ銀行 普通預金"
                      required
                      className="w-full rounded-xl border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3.5 py-2.5 text-sm text-[var(--color-text-strong)] outline-none transition focus:border-[var(--color-primary-400)] focus:ring-4 focus:ring-[var(--focus-ring)]"
                    />
                    <div className="flex flex-wrap items-center gap-1.5 pt-1">
                      <span className="text-[11px] text-[var(--color-text-muted)] mr-1">候補:</span>
                      {NAME_PRESETS.map((preset) => (
                        <button
                          key={preset}
                          type="button"
                          onClick={() => handlePresetClick(preset)}
                          className="inline-flex items-center rounded-lg border border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)] px-2 py-1 text-xs text-[var(--color-text-base)] transition hover:border-[var(--color-border-default)] hover:bg-[var(--color-surface-default)] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[var(--focus-ring)]"
                        >
                          {preset}
                        </button>
                      ))}
                    </div>
                  </div>

                  {/* Currency & Initial Balance */}
                  <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
                    <div className="space-y-2">
                      <label htmlFor="bank-currency" className="text-xs font-semibold text-[var(--color-text-muted)]">
                        通貨
                      </label>
                      <div className="relative">
                        <input
                          id="bank-currency"
                          type="text"
                          value="JPY (日本円)"
                          readOnly
                          disabled
                          className="w-full cursor-not-allowed rounded-xl border border-[var(--color-border-default)] bg-[var(--color-surface-muted)] px-3.5 py-2.5 text-sm text-[var(--color-text-muted)] outline-none"
                        />
                      </div>
                    </div>

                    <div className="space-y-2">
                      <label htmlFor="bank-initial-balance" className="text-xs font-semibold text-[var(--color-text-muted)]">
                        初期残高
                      </label>
                      <div className="relative">
                        <span className="pointer-events-none absolute inset-y-0 left-0 flex items-center pl-3.5 text-sm text-[var(--color-text-muted)]">
                          ¥
                        </span>
                        <input
                          id="bank-initial-balance"
                          type="number"
                          step="1"
                          value={startingBalance}
                          onChange={(e) => setStartingBalance(e.target.value)}
                          className="w-full rounded-xl border border-[var(--color-border-default)] bg-[var(--color-surface-default)] pl-8 pr-3.5 py-2.5 text-sm tabular-nums text-[var(--color-text-strong)] outline-none transition focus:border-[var(--color-primary-400)] focus:ring-4 focus:ring-[var(--focus-ring)]"
                        />
                      </div>
                    </div>
                  </div>

                  {/* Actions */}
                  <div className="flex items-center justify-end gap-3 pt-3 border-t border-[var(--color-border-subtle)]">
                    <Button
                      type="button"
                      variant="secondary"
                      onClick={onClose}
                      disabled={submitting}
                    >
                      キャンセル
                    </Button>
                    <Button
                      type="submit"
                      variant="primary"
                      loading={submitting}
                      loadingLabel="登録中..."
                    >
                      口座を登録
                    </Button>
                  </div>
                </form>
              </Dialog.Panel>
            </Transition.Child>
          </div>
        </div>
      </Dialog>
    </Transition>
  );
}
