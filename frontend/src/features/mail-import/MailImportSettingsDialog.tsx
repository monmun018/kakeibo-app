"use client";

import { Dialog } from "@headlessui/react";
import { Check, Copy, ExternalLink, Mail, RotateCw, ShieldCheck, X } from "lucide-react";
import { useState } from "react";
import { Button } from "../../components/button";
import { useI18n } from "../../components/i18n-provider";
import { useNotification } from "../../components/notification-provider";
import { Badge } from "../../components/ui/badge";
import {
  checkVerification,
  createConnection,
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
  const [verificationSessionId, setVerificationSessionId] = useState<string | null>(null);
  const [showRotateConfirm, setShowRotateConfirm] = useState(false);

  const handleCopy = async () => {
    try {
      await navigator.clipboard.writeText(connection.forwardingAddress);
      setCopied(true);
      notification.success(t("mailImport.onboarding.copied"));
      setTimeout(() => setCopied(false), 2000);
    } catch {
      // Fallback
      setCopied(true);
      setTimeout(() => setCopied(false), 2000);
    }
  };

  const perform = async (operation: () => Promise<void>) => {
    setBusy(true);
    setError("");
    try {
      await operation();
    } catch (reason) {
      setError(mailImportErrorMessage(reason, t, "mailImport.errors.connection"));
    } finally {
      setBusy(false);
    }
  };

  const handleRotate = async () => {
    await perform(async () => {
      const next = await rotateConnection();
      onConnectionChange(next);
      setVerificationSessionId(null);
      setShowRotateConfirm(false);
      notification.success(t("mailImport.onboarding.rotateSuccess"));
    });
  };

  const handleCheck = async () => {
    await perform(async () => {
      const result = await checkVerification();
      setVerificationSessionId(
        result.ready && result.status === "VERIFICATION_READY" ? result.sessionId : null,
      );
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
    });
  };

  const readyToOpen = connection.status === "VERIFICATION_READY" && verificationSessionId !== null;
  const canCompleteSetup = connection.status === "VERIFICATION_OPENED";
  const statusTone = getStatusTone(connection.status);

  return (
    <>
      <Dialog open={open} onClose={onClose} className="relative z-50">
        <div
          className="fixed inset-0 bg-[color-mix(in_oklab,var(--color-neutral-900)_40%,transparent)]"
          aria-hidden="true"
        />
        <div className="fixed inset-0 flex items-center justify-center p-4 overflow-y-auto">
          <Dialog.Panel className="w-full max-w-lg rounded-[18px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] p-6 shadow-xl">
            <div className="flex items-start justify-between">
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
                className="rounded-[8px] p-1.5 text-[var(--color-text-muted)] hover:bg-[var(--color-surface-muted)] hover:text-[var(--color-text-strong)] transition-colors"
              >
                <X className="h-4 w-4" aria-hidden="true" />
              </button>
            </div>

            {error ? (
              <p
                role="alert"
                className="body-sm mt-3 text-[var(--color-error-800)] bg-[var(--color-error-50)] p-2.5 rounded-[8px] border border-[var(--color-error-200)]"
              >
                {error}
              </p>
            ) : null}

            {/* Forwarding Address Box */}
            <div className="mt-5 space-y-2">
              <div className="flex items-center justify-between">
                <label className="text-[13px] font-medium text-[var(--color-text-muted)]">
                  {t("mailImport.onboarding.addressLabel")}
                </label>
                <Badge tone={statusTone}>{t(`mailImport.connectionStatus.${connection.status}`)}</Badge>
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
                  className="shrink-0 h-10 px-3 flex items-center gap-1.5"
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

            {/* Verification Actions */}
            <div className="mt-5 rounded-[12px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-subtle)] p-4 space-y-3">
              <div className="flex items-center justify-between">
                <span className="text-[13px] font-medium text-[var(--color-text-strong)] flex items-center gap-1.5">
                  <ShieldCheck className="h-4 w-4 text-[var(--color-primary-600)]" aria-hidden="true" />
                  {t("mailImport.onboarding.statusLabel")}
                </span>
                <span className="text-[12px] text-[var(--color-text-muted)] font-medium">
                  {t(`mailImport.connectionStatus.${connection.status}`)}
                </span>
              </div>

              <div className="flex flex-wrap gap-2 pt-1">
                <Button
                  type="button"
                  loading={busy}
                  onClick={() => void handleCheck()}
                  className="text-[13px]"
                >
                  {t("mailImport.onboarding.checkVerification")}
                </Button>

                {readyToOpen ? (
                  <Button
                    type="button"
                    variant="secondary"
                    loading={busy}
                    onClick={() => void handleOpenVerification()}
                    className="text-[13px] flex items-center gap-1.5"
                  >
                    <span>{t("mailImport.onboarding.openVerification")}</span>
                    <ExternalLink className="h-3.5 w-3.5" aria-hidden="true" />
                  </Button>
                ) : null}

                {canCompleteSetup ? (
                  <Button
                    type="button"
                    loading={busy}
                    onClick={() => void handleCompleteSetup()}
                    className="text-[13px]"
                  >
                    {t("mailImport.onboarding.completeSetup")}
                  </Button>
                ) : null}
              </div>
            </div>

            {/* Setup Instructions */}
            <div className="mt-4 rounded-[12px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)] p-3.5 space-y-2">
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

            {/* Footer / Secondary Actions */}
            <div className="mt-5 flex items-center justify-between border-t border-[var(--color-border-subtle)] pt-4">
              <button
                type="button"
                onClick={() => setShowRotateConfirm(true)}
                disabled={busy}
                className="text-[12px] font-medium text-[var(--color-text-muted)] hover:text-[var(--color-error-700)] flex items-center gap-1 transition-colors"
              >
                <RotateCw className="h-3.5 w-3.5" aria-hidden="true" />
                <span>{t("mailImport.onboarding.rotate")}</span>
              </button>

              <Button type="button" variant="secondary" onClick={onClose}>
                {t("mailImport.onboarding.close")}
              </Button>
            </div>
          </Dialog.Panel>
        </div>
      </Dialog>

      {/* Rotate Alias Confirmation Dialog */}
      {showRotateConfirm ? (
        <Dialog open onClose={() => setShowRotateConfirm(false)} className="relative z-50">
          <div
            className="fixed inset-0 bg-[color-mix(in_oklab,var(--color-neutral-900)_40%,transparent)]"
            aria-hidden="true"
          />
          <div className="fixed inset-0 flex items-center justify-center p-4">
            <Dialog.Panel className="w-full max-w-md rounded-[18px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] p-6 shadow-xl">
              <Dialog.Title className="text-[18px] font-extrabold tracking-[var(--tracking-medium)] text-[var(--color-text-strong)]">
                {t("mailImport.onboarding.rotateConfirmTitle")}
              </Dialog.Title>
              <Dialog.Description className="mt-2 text-[14px] text-[var(--color-text-muted)] leading-relaxed">
                {t("mailImport.onboarding.rotateConfirmDescription")}
              </Dialog.Description>
              <div className="mt-5 flex justify-end gap-2">
                <Button
                  type="button"
                  variant="secondary"
                  onClick={() => setShowRotateConfirm(false)}
                  disabled={busy}
                >
                  {t("common.cancel")}
                </Button>
                <Button type="button" variant="danger" loading={busy} onClick={() => void handleRotate()}>
                  {t("mailImport.onboarding.rotateConfirmAction")}
                </Button>
              </div>
            </Dialog.Panel>
          </div>
        </Dialog>
      ) : null}
    </>
  );
}
