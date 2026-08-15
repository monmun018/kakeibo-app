"use client";

import { Dialog, Transition } from "@headlessui/react";
import { Check, Copy, ExternalLink, Mail, RotateCw, ShieldCheck, X } from "lucide-react";
import { Fragment, useState } from "react";
import { Button } from "../../components/button";
import { useI18n } from "../../components/i18n-provider";
import { useNotification } from "../../components/notification-provider";
import { Badge } from "../../components/ui/badge";
import {
  checkVerification,
  mailImportErrorMessage,
  openVerification,
  rotateConnection,
  setupComplete,
} from "./api";
import type { MailImportConnection } from "./mail-import-types";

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
  const [copied, setCopied] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [rotateError, setRotateError] = useState("");
  const [checkFeedback, setCheckFeedback] = useState<string | null>(null);
  const [verificationSessionId, setVerificationSessionId] = useState<string | null>(null);
  const [showRotateConfirm, setShowRotateConfirm] = useState(false);

  const isReady = connection.status === "SETUP_READY" || connection.status === "ACTIVE";
  const readyToOpen = connection.status === "VERIFICATION_READY" && verificationSessionId !== null;
  const canCompleteSetup = connection.status === "VERIFICATION_OPENED";
  const statusTone = getStatusTone(connection.status);

  const handleCopy = async () => {
    try {
      if (typeof navigator !== "undefined" && navigator.clipboard?.writeText) {
        await navigator.clipboard.writeText(connection.forwardingAddress);
        setCopied(true);
        notification.success(t("mailImport.onboarding.copied"));
        setTimeout(() => setCopied(false), 2000);
        return;
      }
      throw new Error("Clipboard unavailable");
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
      setVerificationSessionId(null);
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
      if (result.ready && result.status === "VERIFICATION_READY" && result.sessionId) {
        setVerificationSessionId(result.sessionId);
        setCheckFeedback(t("mailImport.onboarding.checkSuccess"));
      } else {
        setVerificationSessionId(null);
        setCheckFeedback(t("mailImport.onboarding.checkNotFound"));
      }
      onConnectionChange({ ...connection, status: result.status });
    });
  };

  const handleOpenVerification = async () => {
    if (!verificationSessionId) return;
    await perform(async () => {
      const redirect = await openVerification(verificationSessionId);
      if (!redirect.redirectPath.startsWith("/api/")) {
        throw { code: "INVALID_REDIRECT" };
      }
      window.location.assign(redirect.redirectPath);
    });
  };

  const handleCompleteSetup = async () => {
    await perform(async () => {
      await setupComplete();
      onConnectionChange({ ...connection, status: "SETUP_READY" });
      notification.success(t("mailImport.onboarding.completeSetup"));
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
                <Dialog.Panel className="w-full max-w-lg max-h-[min(90dvh,640px)] flex flex-col rounded-[18px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] shadow-xl overflow-hidden">
                  {/* Header */}
                  <div className="flex items-start justify-between border-b border-[var(--color-border-subtle)] p-5 shrink-0">
                    <div>
                      <Dialog.Title className="text-[18px] font-extrabold tracking-[var(--tracking-medium)] text-[var(--color-text-strong)] flex items-center gap-2">
                        <Mail className="h-5 w-5 text-[var(--color-primary-600)]" aria-hidden="true" />
                        {t("mailImport.onboarding.settingsTitle")}
                      </Dialog.Title>
                      <Dialog.Description className="mt-1 text-[13px] text-[var(--color-text-muted)]">
                        {t("mailImport.onboarding.settingsDescription")}
                      </Dialog.Description>
                    </div>
                    <button
                      type="button"
                      onClick={onClose}
                      aria-label={t("mailImport.onboarding.close")}
                      className="rounded-[8px] p-2 text-[var(--color-text-muted)] hover:bg-[var(--color-surface-muted)] hover:text-[var(--color-text-strong)] transition-colors min-h-[36px] min-w-[36px] flex items-center justify-center"
                    >
                      <X className="h-4 w-4" aria-hidden="true" />
                    </button>
                  </div>

                  {/* Scrollable Content */}
                  <div className="overflow-y-auto p-5 space-y-4">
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
                          verificationSessionId
                            ? "bg-[var(--color-success-50)] text-[var(--color-success-800)] border-[var(--color-success-200)]"
                            : "bg-[var(--color-accent-50)] text-[var(--color-accent-900)] border-[var(--color-accent-200)]"
                        }`}
                      >
                        {checkFeedback}
                      </p>
                    ) : null}

                    {/* Forwarding Address Box */}
                    <div className="space-y-2">
                      <div className="flex items-center justify-between">
                        <label className="text-[13px] font-medium text-[var(--color-text-muted)]">
                          {t("mailImport.onboarding.addressLabel")}
                        </label>
                        <Badge tone={statusTone}>
                          {t(`mailImport.connectionStatus.${connection.status}`)}
                        </Badge>
                      </div>
                      <div className="flex items-center gap-2">
                        <input
                          type="text"
                          readOnly
                          aria-label={t("mailImport.onboarding.addressLabel")}
                          value={connection.forwardingAddress}
                          className="h-10 w-full rounded-[10px] border border-[var(--color-border-default)] bg-[var(--color-surface-muted)] px-3 font-mono text-[13px] text-[var(--color-text-strong)] select-all focus:outline-none focus:ring-1 focus:ring-[var(--color-primary-500)]"
                        />
                        <Button
                          type="button"
                          variant="secondary"
                          onClick={() => void handleCopy()}
                          className="shrink-0 h-10 px-3.5 flex items-center gap-1.5 min-w-[44px]"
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

                    {/* Status-dependent verification/active state */}
                    {isReady ? (
                      <div className="rounded-[12px] border border-[var(--color-success-200)] bg-[var(--color-success-50)] p-4 flex items-start gap-3">
                        <ShieldCheck
                          className="h-5 w-5 text-[var(--color-success-700)] shrink-0 mt-0.5"
                          aria-hidden="true"
                        />
                        <div>
                          <p className="text-[13px] font-semibold text-[var(--color-success-900)]">
                            {t(`mailImport.connectionStatus.${connection.status}`)}
                          </p>
                          <p className="text-[12px] text-[var(--color-success-800)] mt-0.5 leading-relaxed">
                            {connection.status === "ACTIVE"
                              ? t("mailImport.onboarding.activeDescription")
                              : t("mailImport.onboarding.setupReadyDescription")}
                          </p>
                        </div>
                      </div>
                    ) : (
                      <div className="rounded-[12px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-subtle)] p-4 space-y-3">
                        <div className="flex items-center justify-between">
                          <span className="text-[13px] font-semibold text-[var(--color-text-strong)] flex items-center gap-1.5">
                            <ShieldCheck
                              className="h-4 w-4 text-[var(--color-primary-600)]"
                              aria-hidden="true"
                            />
                            {t("mailImport.onboarding.statusLabel")}
                          </span>
                          <span className="text-[12px] text-[var(--color-text-muted)] font-medium">
                            {t(`mailImport.connectionStatus.${connection.status}`)}
                          </span>
                        </div>

                        <div className="flex flex-wrap gap-2 pt-1">
                          {connection.status === "ADDRESS_ISSUED" ||
                          (connection.status === "VERIFICATION_READY" && !verificationSessionId) ? (
                            <Button
                              type="button"
                              loading={busy}
                              onClick={() => void handleCheck()}
                              className="text-[13px]"
                            >
                              {t("mailImport.onboarding.checkVerification")}
                            </Button>
                          ) : null}

                          {readyToOpen ? (
                            <>
                              <Button
                                type="button"
                                loading={busy}
                                onClick={() => void handleOpenVerification()}
                                className="text-[13px] flex items-center gap-1.5"
                              >
                                <span>{t("mailImport.onboarding.openVerification")}</span>
                                <ExternalLink className="h-3.5 w-3.5" aria-hidden="true" />
                              </Button>
                              <Button
                                type="button"
                                variant="secondary"
                                loading={busy}
                                onClick={() => void handleCheck()}
                                className="text-[13px]"
                              >
                                {t("mailImport.onboarding.recheck")}
                              </Button>
                            </>
                          ) : null}

                          {canCompleteSetup ? (
                            <>
                              <Button
                                type="button"
                                loading={busy}
                                onClick={() => void handleCompleteSetup()}
                                className="text-[13px]"
                              >
                                {t("mailImport.onboarding.completeSetup")}
                              </Button>
                              <Button
                                type="button"
                                variant="secondary"
                                loading={busy}
                                onClick={() => void handleCheck()}
                                className="text-[13px]"
                              >
                                {t("mailImport.onboarding.recheck")}
                              </Button>
                            </>
                          ) : null}
                        </div>
                      </div>
                    )}

                    {/* Setup Instructions */}
                    <div className="rounded-[12px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)] p-4 space-y-2">
                      <p className="text-[12px] font-semibold text-[var(--color-text-strong)]">
                        {t("mailImport.onboarding.stepsTitle")}
                      </p>
                      <ul className="space-y-1.5 text-[12px] text-[var(--color-text-muted)] leading-relaxed">
                        <li>{t("mailImport.onboarding.step1")}</li>
                        <li>{t("mailImport.onboarding.step2")}</li>
                        <li>{t("mailImport.onboarding.step3")}</li>
                        <li>{t("mailImport.onboarding.step4")}</li>
                      </ul>
                    </div>
                  </div>

                  {/* Footer Actions */}
                  <div className="flex items-center justify-between border-t border-[var(--color-border-subtle)] p-4 bg-[var(--color-surface-subtle)] shrink-0">
                    <button
                      type="button"
                      onClick={() => {
                        setRotateError("");
                        setShowRotateConfirm(true);
                      }}
                      disabled={busy}
                      className="text-[13px] font-medium text-[var(--color-text-muted)] hover:text-[var(--color-error-700)] flex items-center gap-1.5 transition-colors p-1"
                    >
                      <RotateCw className="h-3.5 w-3.5" aria-hidden="true" />
                      <span>{t("mailImport.onboarding.rotate")}</span>
                    </button>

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

      {/* Rotate Alias Confirmation Dialog */}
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
                <Dialog.Panel className="w-full max-w-md rounded-[18px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] p-6 shadow-xl">
                  <Dialog.Title className="text-[18px] font-extrabold tracking-[var(--tracking-medium)] text-[var(--color-text-strong)]">
                    {t("mailImport.onboarding.rotateConfirmTitle")}
                  </Dialog.Title>
                  <Dialog.Description className="mt-2 text-[14px] text-[var(--color-text-muted)] leading-relaxed">
                    {t("mailImport.onboarding.rotateConfirmDescription")}
                  </Dialog.Description>

                  {rotateError ? (
                    <p
                      role="alert"
                      className="body-sm mt-4 text-[var(--color-error-800)] bg-[var(--color-error-50)] p-3 rounded-[10px] border border-[var(--color-error-200)]"
                    >
                      {rotateError}
                    </p>
                  ) : null}

                  <div className="mt-5 flex justify-end gap-2">
                    <Button
                      type="button"
                      variant="secondary"
                      onClick={() => {
                        setShowRotateConfirm(false);
                        setRotateError("");
                      }}
                      disabled={busy}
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
