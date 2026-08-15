"use client";

import { Check, Copy, Mail, Settings } from "lucide-react";
import { useCallback, useEffect, useState } from "react";
import { Button } from "../../components/button";
import { useI18n } from "../../components/i18n-provider";
import { useNotification } from "../../components/notification-provider";
import { Badge } from "../../components/ui/badge";
import { ErrorState, LoadingState } from "../../components/ui/empty-state";
import { Surface } from "../../components/ui/surface";
import { createRun, getConnection, mailImportErrorMessage } from "./api";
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
  const [copied, setCopied] = useState(false);
  const [settingsOpen, setSettingsOpen] = useState(false);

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
      await navigator.clipboard.writeText(connection.forwardingAddress);
      setCopied(true);
      notification.success(t("mailImport.onboarding.copied"));
      setTimeout(() => setCopied(false), 2000);
    } catch {
      setCopied(true);
      setTimeout(() => setCopied(false), 2000);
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

  const canStartRun = connection.status === "SETUP_READY" || connection.status === "ACTIVE";
  const statusTone = getStatusTone(connection.status);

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
                className="rounded p-1 text-[var(--color-text-muted)] hover:bg-[var(--color-surface-default)] hover:text-[var(--color-text-strong)] transition-colors"
                title={t("mailImport.onboarding.copy")}
                aria-label={t("mailImport.onboarding.copy")}
              >
                {copied ? (
                  <Check className="h-3.5 w-3.5 text-[var(--color-success-600)]" aria-hidden="true" />
                ) : (
                  <Copy className="h-3.5 w-3.5" aria-hidden="true" />
                )}
              </button>
            </div>

            <Button
              type="button"
              variant="secondary"
              onClick={() => setSettingsOpen(true)}
              className="h-8 px-2.5 text-[12px] flex items-center gap-1.5"
            >
              <Settings className="h-3.5 w-3.5" aria-hidden="true" />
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
              className="h-9 rounded-[10px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 text-[13px] text-[var(--color-text-strong)]"
            >
              <option value="2w">{t("mailImport.ranges.2w")}</option>
              <option value="1m">{t("mailImport.ranges.1m")}</option>
              <option value="3m">{t("mailImport.ranges.3m")}</option>
            </select>

            <Button
              type="button"
              disabled={!canStartRun}
              loading={busy}
              onClick={() => void handleStartRun()}
              className="h-9 px-4 text-[13px]"
            >
              {t("mailImport.onboarding.startRun")}
            </Button>
          </div>
        </div>

        {!canStartRun ? (
          <div className="mt-3 flex items-center justify-between border-t border-[var(--color-border-subtle)] pt-2.5">
            <p className="text-[12px] text-[var(--color-text-muted)]">
              {t("mailImport.onboarding.runUnavailable")}
            </p>
            <button
              type="button"
              onClick={() => setSettingsOpen(true)}
              className="text-[12px] font-medium text-[var(--color-primary-600)] hover:underline"
            >
              {t("mailImport.onboarding.settingsTitle")} &rarr;
            </button>
          </div>
        ) : null}

        {error ? (
          <p
            role="alert"
            className="body-sm mt-3 text-[var(--color-error-800)] bg-[var(--color-error-50)] p-2 rounded-[8px]"
          >
            {error}
          </p>
        ) : null}
      </Surface>

      {/* Connection Settings Dialog */}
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
