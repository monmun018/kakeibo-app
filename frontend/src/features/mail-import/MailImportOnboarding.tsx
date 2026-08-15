"use client";

import { Dialog, Transition } from "@headlessui/react";
import { Check, Copy, ExternalLink, Mail, RotateCw, Settings, ShieldCheck } from "lucide-react";
import { Fragment, useCallback, useEffect, useState } from "react";
import { Button } from "../../components/button";
import { useI18n } from "../../components/i18n-provider";
import { useNotification } from "../../components/notification-provider";
import { Badge } from "../../components/ui/badge";
import { ErrorState, LoadingState } from "../../components/ui/empty-state";
import { Surface } from "../../components/ui/surface";
import {
  checkVerification,
  createRun,
  getConnection,
  mailImportErrorMessage,
  openVerification,
  rotateConnection,
  setupComplete,
} from "./api";
import type { MailImportConnection, MailImportRange } from "./mail-import-types";
import { MailImportRunPanel } from "./MailImportRunPanel";
import { MailImportSettingsDialog } from "./MailImportSettingsDialog";

function getStatusTone(status: string): "success" | "warning" | "info" | "neutral" {
  if (status === "ACTIVE" || status === "SETUP_READY") return "success";
  if (status === "VERIFICATION_READY" || status === "VERIFICATION_OPENED") return "warning";
  if (status === "ADDRESS_ISSUED") return "info";
  return "neutral";
}

export function MailImportOnboarding() {
  const { t } = useI18n();
  const notification = useNotification();
  const [connection, setConnection] = useState<MailImportConnection | null>(null);
  const [range, setRange] = useState<MailImportRange>("2w");
  const [runId, setRunId] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [rotateError, setRotateError] = useState("");
  const [checkFeedback, setCheckFeedback] = useState<string | null>(null);
  const [verificationSessionId, setVerificationSessionId] = useState<string | null>(null);
  const [copied, setCopied] = useState(false);
  const [settingsOpen, setSettingsOpen] = useState(false);
  const [showRotateConfirm, setShowRotateConfirm] = useState(false);

  const load = useCallback(async () => {
    setLoading(true);
    setError("");
    try {
      setConnection(await getConnection());
    } catch (reason) {
      setError(mailImportErrorMessage(reason, t, "mailImport.errors.connection"));
    } finally {
      setLoading(false);
    }
  }, [t]);

  useEffect(() => {
    void load();
  }, [load]);

  const handleCopy = async () => {
    if (!connection) return;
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
      setConnection((current) => (current ? { ...current, status: result.status } : current));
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
      await load();
      notification.success(t("mailImport.onboarding.completeSetup"));
    });
  };

  const handleRotate = async () => {
    setBusy(true);
    setRotateError("");
    try {
      const next = await rotateConnection();
      setConnection(next);
      setVerificationSessionId(null);
      setShowRotateConfirm(false);
      notification.success(t("mailImport.onboarding.rotateSuccess"));
    } catch (reason) {
      setRotateError(mailImportErrorMessage(reason, t, "mailImport.errors.connection"));
    } finally {
      setBusy(false);
    }
  };

  const handleStartRun = async () => {
    setBusy(true);
    setError("");
    try {
      const result = await createRun(range);
      setRunId(result.runId);
      notification.success(t("mailImport.onboarding.runStarted"));
    } catch (reason) {
      setError(mailImportErrorMessage(reason, t, "mailImport.errors.connection"));
    } finally {
      setBusy(false);
    }
  };

  if (loading) return <LoadingState label={t("mailImport.onboarding.loading")} />;
  if (!connection) {
    return (
      <ErrorState
        title={error || t("mailImport.errors.connection")}
        action={<Button onClick={() => void load()}>{t("common.refresh")}</Button>}
      />
    );
  }

  const isReady = connection.status === "SETUP_READY" || connection.status === "ACTIVE";
  const readyToOpen = connection.status === "VERIFICATION_READY" && verificationSessionId !== null;
  const canCompleteSetup = connection.status === "VERIFICATION_OPENED";
  const statusTone = getStatusTone(connection.status);

  // 1. First-run Onboarding State (when forwarding is not yet complete)
  if (!isReady) {
    return (
      <div className="space-y-4">
        <Surface padding="lg" className="border border-[var(--color-border-subtle)] space-y-5">
          <div className="flex flex-col gap-2 sm:flex-row sm:items-center sm:justify-between">
            <div>
              <p className="eyebrow-label text-[var(--color-text-muted)]">
                {t("mailImport.onboarding.eyebrow")}
              </p>
              <h2 className="headline-md mt-1 text-[var(--color-text-strong)] flex items-center gap-2">
                <Mail className="h-5 w-5 text-[var(--color-primary-600)]" aria-hidden="true" />
                {t("mailImport.onboarding.title")}
              </h2>
            </div>
            <Badge tone={statusTone} className="self-start sm:self-auto">
              {t(`mailImport.connectionStatus.${connection.status}`)}
            </Badge>
          </div>

          <p className="body-md text-[var(--color-text-muted)]">
            {t("mailImport.onboarding.settingsDescription")}
          </p>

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

          {/* Stepper instructions */}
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
                  connection.status === "VERIFICATION_READY"
                    ? "font-semibold text-[var(--color-primary-800)]"
                    : ""
                }
              >
                {t("mailImport.onboarding.step3")}
              </li>
              <li
                className={
                  connection.status === "VERIFICATION_OPENED"
                    ? "font-semibold text-[var(--color-primary-800)]"
                    : ""
                }
              >
                {t("mailImport.onboarding.step4")}
              </li>
            </ul>
          </div>

          {/* State-dependent CTA Actions */}
          <div className="flex flex-wrap items-center gap-3 pt-1">
            {connection.status === "ADDRESS_ISSUED" ||
            (connection.status === "VERIFICATION_READY" && !verificationSessionId) ? (
              <Button type="button" loading={busy} onClick={() => void handleCheck()} className="h-11 px-5">
                {t("mailImport.onboarding.checkVerification")}
              </Button>
            ) : null}

            {readyToOpen ? (
              <>
                <Button
                  type="button"
                  loading={busy}
                  onClick={() => void handleOpenVerification()}
                  className="h-11 px-5 flex items-center gap-2"
                >
                  <span>{t("mailImport.onboarding.openVerification")}</span>
                  <ExternalLink className="h-4 w-4" aria-hidden="true" />
                </Button>
                <Button
                  type="button"
                  variant="secondary"
                  loading={busy}
                  onClick={() => void handleCheck()}
                  className="h-11 px-4"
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
                  className="h-11 px-5"
                >
                  {t("mailImport.onboarding.completeSetup")}
                </Button>
                <Button
                  type="button"
                  variant="secondary"
                  loading={busy}
                  onClick={() => void handleCheck()}
                  className="h-11 px-4"
                >
                  {t("mailImport.onboarding.recheck")}
                </Button>
              </>
            ) : null}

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
        </Surface>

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
                      <Button
                        type="button"
                        variant="danger"
                        loading={busy}
                        onClick={() => void handleRotate()}
                      >
                        {t("mailImport.onboarding.rotateConfirmAction")}
                      </Button>
                    </div>
                  </Dialog.Panel>
                </Transition.Child>
              </div>
            </div>
          </Dialog>
        </Transition>
      </div>
    );
  }

  // 2. Active / Ready State: Compact Status & Action Bar
  return (
    <div className="space-y-4">
      <Surface padding="md" className="border border-[var(--color-border-subtle)]">
        <div className="flex flex-col gap-4 lg:flex-row lg:items-center lg:justify-between">
          {/* Left: Status & Quick Copy Address */}
          <div className="flex flex-wrap items-center gap-3">
            <div className="flex items-center gap-2">
              <Mail className="h-4 w-4 text-[var(--color-primary-600)] shrink-0" aria-hidden="true" />
              <Badge tone={statusTone}>{t(`mailImport.connectionStatus.${connection.status}`)}</Badge>
            </div>

            <div className="flex items-center gap-1.5 rounded-[10px] border border-[var(--color-border-default)] bg-[var(--color-surface-muted)] px-2.5 py-1">
              <span className="font-mono text-[13px] text-[var(--color-text-strong)] select-all max-w-[240px] sm:max-w-xs md:max-w-sm truncate">
                {connection.forwardingAddress}
              </span>
              <button
                type="button"
                onClick={() => void handleCopy()}
                className="rounded p-1.5 text-[var(--color-text-muted)] hover:bg-[var(--color-surface-default)] hover:text-[var(--color-text-strong)] transition-colors min-h-[32px] min-w-[32px] flex items-center justify-center"
                title={t("mailImport.onboarding.copy")}
                aria-label={t("mailImport.onboarding.copy")}
              >
                {copied ? (
                  <Check className="h-4 w-4 text-[var(--color-success-600)]" aria-hidden="true" />
                ) : (
                  <Copy className="h-4 w-4" aria-hidden="true" />
                )}
              </button>
            </div>

            <Button
              type="button"
              variant="secondary"
              onClick={() => setSettingsOpen(true)}
              className="px-3 flex items-center gap-1.5 text-[13px]"
            >
              <Settings className="h-4 w-4" aria-hidden="true" />
              <span>{t("mailImport.onboarding.settings")}</span>
            </Button>
          </div>

          {/* Right: Period & Start Import Button */}
          <div className="flex flex-wrap items-center gap-2">
            <label className="sr-only" htmlFor="mail-import-range">
              {t("mailImport.onboarding.range")}
            </label>
            <select
              id="mail-import-range"
              aria-label={t("mailImport.onboarding.range")}
              value={range}
              onChange={(event) => setRange(event.target.value as MailImportRange)}
              className="h-10 rounded-[10px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 text-[13px] text-[var(--color-text-strong)]"
            >
              <option value="2w">{t("mailImport.ranges.2w")}</option>
              <option value="1m">{t("mailImport.ranges.1m")}</option>
              <option value="3m">{t("mailImport.ranges.3m")}</option>
            </select>

            <Button
              type="button"
              loading={busy}
              onClick={() => void handleStartRun()}
              className="h-10 px-4 text-[13px]"
            >
              {t("mailImport.onboarding.startRun")}
            </Button>
          </div>
        </div>

        {error ? (
          <p
            role="alert"
            className="body-sm mt-3 text-[var(--color-error-800)] bg-[var(--color-error-50)] p-2 rounded-[8px]"
          >
            {error}
          </p>
        ) : null}
      </Surface>

      {/* Connection Settings Dialog (for maintenance / rotate alias) */}
      <MailImportSettingsDialog
        open={settingsOpen}
        onClose={() => setSettingsOpen(false)}
        connection={connection}
        onConnectionChange={(next) => setConnection(next)}
      />

      {/* Active Run Panel */}
      {runId ? <MailImportRunPanel runId={runId} /> : null}
    </div>
  );
}
