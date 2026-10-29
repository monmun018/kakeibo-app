"use client";

import { Dialog, Transition } from "@headlessui/react";
import { useQuery } from "@tanstack/react-query";
import { Check, Copy, Mail, RotateCw, X } from "lucide-react";
import { Fragment, useState } from "react";
import { Button } from "../../components/button";
import { useI18n } from "../../components/i18n-provider";
import { useNotification } from "../../components/notification-provider";
import { copyTextToClipboard } from "../../lib/clipboard";
import { useSafeQueryClient } from "../../lib/query-client";
import { Badge } from "../../components/ui/badge";
import {
  checkVerification,
  listAccounts,
  mailImportErrorMessage,
  rotateConnection,
  setDefaultAccount,
} from "./api";
import { GmailFilterHelper } from "./GmailFilterHelper";
import type { MailImportAccount, MailImportConnection } from "./mail-import-types";

function getStatusTone(status: string): "success" | "warning" | "info" | "neutral" {
  if (status === "ACTIVE" || status === "SETUP_READY") return "success";
  if (status === "VERIFICATION_READY" || status === "VERIFICATION_OPENED") return "warning";
  if (status === "ADDRESS_ISSUED") return "info";
  return "neutral";
}

export function MailImportSettingsDialog({
  open,
  onClose,
  connection,
  onConnectionChange,
}: {
  open: boolean;
  onClose: () => void;
  connection: MailImportConnection;
  onConnectionChange: (next: MailImportConnection) => void;
}) {
  const { t } = useI18n();
  const notification = useNotification();
  const queryClient = useSafeQueryClient();
  const [copied, setCopied] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [rotateError, setRotateError] = useState("");
  const [checkFeedback, setCheckFeedback] = useState<string | null>(null);
  const [showRotateConfirm, setShowRotateConfirm] = useState(false);

  const isReady = connection.status === "SETUP_READY" || connection.status === "ACTIVE";
  const statusTone = getStatusTone(connection.status);

  const { data: accounts = [] } = useQuery<MailImportAccount[]>(
    {
      queryKey: ["mail-import", "settings-accounts"],
      queryFn: async () => {
        try {
          return await listAccounts();
        } catch {
          return [];
        }
      },
      enabled: open,
      staleTime: 0,
    },
    queryClient,
  );

  const jpyAccounts = accounts.filter((account) => account.currency === "JPY");
  const selectedAccountId = jpyAccounts.some((a) => a.id === connection.defaultAccountId)
    ? (connection.defaultAccountId ?? "")
    : "";

  const handleDefaultAccountChange = async (accountId: string) => {
    setBusy(true);
    setError("");
    try {
      const nextAccountId = accountId === "" ? null : accountId;
      const updated = await setDefaultAccount(nextAccountId);
      onConnectionChange(updated);
      notification.success(
        nextAccountId
          ? t("mailImport.settings.defaultAccountUpdated")
          : t("mailImport.settings.defaultAccountCleared"),
      );
    } catch (reason) {
      setError(mailImportErrorMessage(reason, t, "mailImport.errors.defaultAccount"));
    } finally {
      setBusy(false);
    }
  };

  const handleCopy = async () => {
    try {
      await copyTextToClipboard(connection.forwardingAddress);
      setCopied(true);
      notification.success(t("mailImport.onboarding.copied"));
      setTimeout(() => setCopied(false), 2000);
    } catch {
      setCopied(false);
      notification.error(t("mailImport.onboarding.copyFailed"));
    }
  };

  const perform = async (operation: () => Promise<void>) => {
    setBusy(true);
    setError("");
    setCheckFeedback(null);
    try {
      await operation();
    } catch (reason) {
      setError(mailImportErrorMessage(reason, t, "mailImport.errors.connection"));
    } finally {
      setBusy(false);
    }
  };

  const handleRotate = async () => {
    setBusy(true);
    setRotateError("");
    try {
      const next = await rotateConnection();
      onConnectionChange(next);
      setShowRotateConfirm(false);
      notification.success(t("mailImport.onboarding.rotateSuccess"));
    } catch (reason) {
      setRotateError(mailImportErrorMessage(reason, t, "mailImport.errors.connection"));
    } finally {
      setBusy(false);
    }
  };

  const handleCheck = async () => {
    await perform(async () => {
      const result = await checkVerification();
      if (result.ready && (result.status === "SETUP_READY" || result.status === "ACTIVE")) {
        onConnectionChange({ ...connection, status: result.status });
        setCheckFeedback(t("mailImport.onboarding.checkSuccess"));
        notification.success(t("mailImport.onboarding.checkSuccess"));
      } else {
        setCheckFeedback(t("mailImport.onboarding.checkNotFound"));
        onConnectionChange({ ...connection, status: result.status });
      }
    });
  };

  return (
    <>
      <Transition show={open} as={Fragment}>
        <Dialog onClose={onClose} className="relative z-50">
          <Transition.Child
            as={Fragment}
            enter="transition-opacity ease-out duration-200"
            enterFrom="opacity-0"
            enterTo="opacity-100"
            leave="transition-opacity ease-in duration-150"
            leaveFrom="opacity-100"
            leaveTo="opacity-0"
          >
            <div
              className="fixed inset-0 bg-[color-mix(in_oklab,var(--color-neutral-900)_40%,transparent)]"
              aria-hidden="true"
            />
          </Transition.Child>

          <div className="fixed inset-0 overflow-y-auto">
            <div className="flex min-h-full items-center justify-center p-4">
              <Transition.Child
                as={Fragment}
                enter="transition ease-out duration-200 transform"
                enterFrom="opacity-0 scale-95"
                enterTo="opacity-100 scale-100"
                leave="transition ease-in duration-150 transform"
                leaveFrom="opacity-100 scale-100"
                leaveTo="opacity-0 scale-95"
              >
                <Dialog.Panel className="w-full max-w-2xl max-h-[min(90dvh,720px)] flex flex-col rounded-[18px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] shadow-xl overflow-hidden">
                  {/* Header */}
                  <div
                    data-ui="mail-import-settings-header"
                    className="flex items-center justify-between border-b border-[var(--color-border-subtle)] px-6 py-4 shrink-0"
                  >
                    <div className="flex items-center gap-2.5 min-w-0">
                      <div className="flex h-9 w-9 shrink-0 items-center justify-center rounded-[10px] bg-[var(--color-primary-50)] text-[var(--color-primary-600)]">
                        <Mail className="h-4 w-4" aria-hidden="true" />
                      </div>
                      <div className="flex items-center gap-2 min-w-0">
                        <Dialog.Title className="headline-sm text-[var(--color-text-strong)] text-[16px]">
                          {t("mailImport.onboarding.settingsTitle")}
                        </Dialog.Title>
                        <Badge tone={statusTone} className="shrink-0">
                          {t(`mailImport.connectionStatus.${connection.status}`)}
                        </Badge>
                      </div>
                    </div>
                    <button
                      type="button"
                      onClick={onClose}
                      className="rounded-[8px] p-1.5 text-[var(--color-text-muted)] hover:bg-[var(--color-surface-muted)] hover:text-[var(--color-text-strong)] transition-colors shrink-0"
                      aria-label={t("mailImport.onboarding.close")}
                    >
                      <X className="h-4 w-4" aria-hidden="true" />
                    </button>
                  </div>

                  {/* Body Content - Scrollable */}
                  <div className="flex-1 overflow-y-auto p-6 space-y-5">

                    {error ? (
                      <p
                        role="alert"
                        className="body-sm text-[var(--color-error-800)] bg-[var(--color-error-50)] p-3 rounded-[10px] border border-[var(--color-error-200)]"
                      >
                        {error}
                      </p>
                    ) : null}

                    {checkFeedback ? (
                      <p
                        role="status"
                        className={`body-sm p-3 rounded-[10px] border ${
                          isReady
                            ? "bg-[var(--color-success-50)] text-[var(--color-success-800)] border-[var(--color-success-200)]"
                            : "bg-[var(--color-accent-50)] text-[var(--color-accent-900)] border-[var(--color-accent-200)]"
                        }`}
                      >
                        {checkFeedback}
                      </p>
                    ) : null}

                    {/* Default JPY Account Box */}
                    <div className="space-y-2">
                      <div className="flex items-center justify-between">
                        <label
                          htmlFor="mail-import-default-account-select"
                          className="text-[13px] font-medium text-[var(--color-text-muted)] block"
                        >
                          {t("mailImport.settings.defaultAccountLabel")}
                        </label>
                        {selectedAccountId ? (
                          <button
                            type="button"
                            disabled={busy}
                            onClick={() => void handleDefaultAccountChange("")}
                            className="text-[12px] font-medium text-[var(--color-text-muted)] hover:text-[var(--color-error-700)] transition-colors disabled:opacity-50"
                          >
                            {t("mailImport.settings.clearDefaultAccount")}
                          </button>
                        ) : null}
                      </div>
                      <select
                        id="mail-import-default-account-select"
                        aria-label={t("mailImport.settings.defaultAccountLabel")}
                        value={selectedAccountId}
                        disabled={busy}
                        onChange={(e) => void handleDefaultAccountChange(e.target.value)}
                        className="h-11 w-full rounded-[12px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 text-[14px] text-[var(--color-text-strong)] focus:outline-none focus:ring-1 focus:ring-[var(--color-primary-500)]"
                      >
                        <option value="">{t("mailImport.settings.noDefaultAccount")}</option>
                        {jpyAccounts.map((account) => (
                          <option key={account.id} value={account.id}>
                            {account.name}
                          </option>
                        ))}
                      </select>
                      <p className="text-[12px] text-[var(--color-text-muted)] leading-relaxed">
                        {t("mailImport.settings.defaultAccountDescription")}
                      </p>
                    </div>

                    {/* Forwarding Address Box */}
                    <div className="space-y-2">
                      <label className="text-[13px] font-medium text-[var(--color-text-muted)] block">
                        {t("mailImport.onboarding.addressLabel")}
                      </label>
                      <div className="flex items-center gap-2">
                        <input
                          type="text"
                          readOnly
                          aria-label={t("mailImport.onboarding.addressLabel")}
                          value={connection.forwardingAddress}
                          className="h-11 w-full rounded-[12px] border border-[var(--color-border-default)] bg-[var(--color-surface-muted)] px-3 font-mono text-[14px] text-[var(--color-text-strong)] select-all focus:outline-none focus:ring-1 focus:ring-[var(--color-primary-500)]"
                        />
                        <Button
                          type="button"
                          variant="secondary"
                          onClick={() => void handleCopy()}
                          className="shrink-0 h-11 px-4 flex items-center gap-2 min-w-[44px]"
                          aria-label={t("mailImport.onboarding.copy")}
                        >
                          {copied ? (
                            <>
                              <Check className="h-4 w-4 text-[var(--color-success-600)]" aria-hidden="true" />
                              <span>{t("mailImport.onboarding.copied")}</span>
                            </>
                          ) : (
                            <>
                              <Copy className="h-4 w-4" aria-hidden="true" />
                              <span>{t("mailImport.onboarding.copy")}</span>
                            </>
                          )}
                        </Button>
                      </div>
                    </div>

                    {/* Instructions Accordion/Box */}
                    <div className="rounded-[14px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)] p-4 space-y-2.5">
                      <p className="text-[13px] font-bold text-[var(--color-text-strong)]">
                        {t("mailImport.onboarding.stepsTitle")}
                      </p>
                      <ul className="space-y-2 text-[13px] text-[var(--color-text-muted)] leading-relaxed">
                        <li
                          className={
                            connection.status === "ADDRESS_ISSUED"
                              ? "font-semibold text-[var(--color-text-strong)]"
                              : ""
                          }
                        >
                          {t("mailImport.onboarding.step1")}
                        </li>
                        <li
                          className={
                            connection.status === "ADDRESS_ISSUED"
                              ? "font-semibold text-[var(--color-text-strong)]"
                              : ""
                          }
                        >
                          {t("mailImport.onboarding.step2")}
                        </li>
                        <li
                          className={
                            connection.status === "ADDRESS_ISSUED"
                              ? "font-semibold text-[var(--color-text-strong)]"
                              : ""
                          }
                        >
                          {t("mailImport.onboarding.step3")}
                        </li>
                        <li>{t("mailImport.onboarding.step4")}</li>
                      </ul>
                    </div>

                    {/* Gmail Filter Criteria Helper */}
                    <GmailFilterHelper defaultExpanded={!isReady} />

                    {/* CTA Actions */}
                    {!isReady ? (
                      <div className="flex flex-wrap items-center gap-3 pt-1">
                        <Button
                          type="button"
                          loading={busy}
                          onClick={() => void handleCheck()}
                          className="h-11 px-5"
                        >
                          {t("mailImport.onboarding.checkVerification")}
                        </Button>

                        <button
                          type="button"
                          onClick={() => {
                            setRotateError("");
                            setShowRotateConfirm(true);
                          }}
                          disabled={busy}
                          className="ml-auto text-[13px] font-medium text-[var(--color-text-muted)] hover:text-[var(--color-error-700)] flex items-center gap-1.5 transition-colors p-2"
                        >
                          <RotateCw className="h-3.5 w-3.5" aria-hidden="true" />
                          <span>{t("mailImport.onboarding.rotate")}</span>
                        </button>
                      </div>
                    ) : (
                      <div className="rounded-[14px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] p-4 flex items-center justify-between">
                        <div>
                          <p className="text-[13px] font-medium text-[var(--color-text-strong)]">
                            {t("mailImport.onboarding.rotatePrompt")}
                          </p>
                          <p className="text-[12px] text-[var(--color-text-muted)] mt-0.5">
                            {t("mailImport.onboarding.rotateConfirmDescription")}
                          </p>
                        </div>
                        <Button
                          type="button"
                          variant="secondary"
                          disabled={busy}
                          onClick={() => {
                            setRotateError("");
                            setShowRotateConfirm(true);
                          }}
                          className="h-9 px-3 text-[13px] shrink-0"
                        >
                          {t("mailImport.onboarding.rotate")}
                        </Button>
                      </div>
                    )}
                  </div>

                  {/* Footer */}
                  <div className="border-t border-[var(--color-border-subtle)] px-6 py-3.5 bg-[var(--color-surface-muted)] flex justify-end shrink-0">
                    <Button type="button" variant="secondary" onClick={onClose}>
                      {t("mailImport.onboarding.close")}
                    </Button>
                  </div>
                </Dialog.Panel>
              </Transition.Child>
            </div>
          </div>
        </Dialog>
      </Transition>

      {/* Rotate Confirmation Dialog */}
      <Transition show={showRotateConfirm} as={Fragment}>
        <Dialog
          onClose={() => {
            setShowRotateConfirm(false);
            setRotateError("");
          }}
          className="relative z-50"
        >
          <Transition.Child
            as={Fragment}
            enter="transition-opacity ease-out duration-200"
            enterFrom="opacity-0"
            enterTo="opacity-100"
            leave="transition-opacity ease-in duration-150"
            leaveFrom="opacity-100"
            leaveTo="opacity-0"
          >
            <div
              className="fixed inset-0 bg-[color-mix(in_oklab,var(--color-neutral-900)_40%,transparent)]"
              aria-hidden="true"
            />
          </Transition.Child>

          <div className="fixed inset-0 overflow-y-auto">
            <div className="flex min-h-full items-center justify-center p-4">
              <Transition.Child
                as={Fragment}
                enter="transition ease-out duration-200 transform"
                enterFrom="opacity-0 scale-95"
                enterTo="opacity-100 scale-100"
                leave="transition ease-in duration-150 transform"
                leaveFrom="opacity-100 scale-100"
                leaveTo="opacity-0 scale-95"
              >
                <Dialog.Panel className="w-full max-w-md rounded-[16px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] p-6 shadow-xl space-y-4">
                  <Dialog.Title className="headline-sm text-[var(--color-text-strong)]">
                    {t("mailImport.onboarding.rotateConfirmTitle")}
                  </Dialog.Title>
                  <Dialog.Description className="body-sm text-[var(--color-text-muted)] leading-relaxed">
                    {t("mailImport.onboarding.rotateConfirmDescription")}
                  </Dialog.Description>

                  {rotateError ? (
                    <p
                      role="alert"
                      className="body-sm text-[var(--color-error-800)] bg-[var(--color-error-50)] p-3 rounded-[10px] border border-[var(--color-error-200)]"
                    >
                      {rotateError}
                    </p>
                  ) : null}

                  <div className="flex justify-end gap-3 pt-2">
                    <Button
                      type="button"
                      variant="secondary"
                      disabled={busy}
                      onClick={() => {
                        setShowRotateConfirm(false);
                        setRotateError("");
                      }}
                    >
                      {t("common.cancel")}
                    </Button>
                    <Button type="button" variant="danger" loading={busy} onClick={() => void handleRotate()}>
                      {t("mailImport.onboarding.rotateConfirmAction")}
                    </Button>
                  </div>
                </Dialog.Panel>
              </Transition.Child>
            </div>
          </div>
        </Dialog>
      </Transition>
    </>
  );
}
