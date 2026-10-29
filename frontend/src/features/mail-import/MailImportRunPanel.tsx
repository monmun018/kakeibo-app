"use client";

import { CheckCircle2, Clock, Loader2, XCircle } from "lucide-react";
import { useCallback, useRef, useState, useSyncExternalStore } from "react";
import { useI18n } from "../../components/i18n-provider";
import { Badge } from "../../components/ui/badge";
import { ErrorState, LoadingState } from "../../components/ui/empty-state";
import { Surface } from "../../components/ui/surface";
import { getRun, listRuns, mailImportErrorMessage } from "./api";
import type { MailImportRun } from "./mail-import-types";

const terminal = new Set<MailImportRun["status"]>(["SUCCEEDED", "PARTIAL", "FAILED_PERMANENT", "TIMED_OUT"]);

function getRunStatusTone(
  status: MailImportRun["status"],
): "success" | "warning" | "error" | "info" | "neutral" {
  if (status === "SUCCEEDED") return "success";
  if (status === "PARTIAL") return "warning";
  if (status === "FAILED_PERMANENT" || status === "TIMED_OUT") return "error";
  if (status === "RUNNING") return "info";
  return "neutral";
}

export function MailImportRunPanel({
  runId,
  onTerminal,
  history = false,
}: {
  runId?: string;
  onTerminal?: (run: MailImportRun) => void;
  history?: boolean;
}) {
  const { t } = useI18n();
  const [run, setRun] = useState<MailImportRun | null>(null);
  const [runs, setRuns] = useState<MailImportRun[]>([]);
  const [error, setError] = useState("");
  const onTerminalRef = useRef(onTerminal);
  onTerminalRef.current = onTerminal;

  const subscribeRunPolling = useCallback(() => {
    let active = true;
    let timer: number | undefined;
    let polls = 0;
    const refresh = async () => {
      try {
        const next = history ? (await listRuns()).items : runId ? await getRun(runId) : null;
        if (!active) return;
        if (history) setRuns(next as MailImportRun[]);
        else setRun(next as MailImportRun | null);
        const status = history ? undefined : (next as MailImportRun | null)?.status;
        if (!status || terminal.has(status)) {
          if (status && terminal.has(status) && next) {
            onTerminalRef.current?.(next as MailImportRun);
          }
          return;
        }
        polls += 1;
        timer = window.setTimeout(() => void refresh(), polls === 1 ? 2_000 : 5_000);
      } catch (reason) {
        if (active) setError(mailImportErrorMessage(reason, t, "mailImport.errors.run"));
      }
    };
    void refresh();
    return () => {
      active = false;
      if (timer !== undefined) window.clearTimeout(timer);
    };
  }, [history, runId, t]);

  useSyncExternalStore(
    subscribeRunPolling,
    () => null,
    () => null,
  );

  if (error) return <ErrorState variant="compact" title={error} />;
  if (history)
    return (
      <div className="space-y-3">
        {runs.map((item) => (
          <Surface key={item.id} padding="md" className="border border-[var(--color-border-subtle)]">
            <div className="flex items-center justify-between">
              <span className="text-[13px] font-semibold text-[var(--color-text-strong)]">
                {t(`mailImport.ranges.${item.range}`)}
              </span>
              <Badge tone={getRunStatusTone(item.status)}>{t(`mailImport.run.status.${item.status}`)}</Badge>
            </div>
            <p className="body-sm mt-1 text-[var(--color-text-muted)] text-[12px]">{item.updatedAt}</p>
          </Surface>
        ))}
        {runs.length === 0 ? <LoadingState variant="compact" label={t("mailImport.history.empty")} /> : null}
      </div>
    );

  if (!run) return <LoadingState variant="compact" label={t("mailImport.run.loading")} />;

  const isRunning = run.status === "QUEUED" || run.status === "RUNNING";
  const isSuccess = run.status === "SUCCEEDED";
  const isFailed = run.status === "FAILED_PERMANENT" || run.status === "TIMED_OUT";

  return (
    <Surface padding="md" className="border border-[var(--color-border-subtle)] space-y-3">
      <div className="flex items-center justify-between">
        <div className="flex items-center gap-2.5">
          {isRunning ? (
            <Loader2 className="h-4 w-4 animate-spin text-[var(--color-primary-600)]" aria-hidden="true" />
          ) : isSuccess ? (
            <CheckCircle2 className="h-4 w-4 text-[var(--color-success-600)]" aria-hidden="true" />
          ) : isFailed ? (
            <XCircle className="h-4 w-4 text-[var(--color-error-600)]" aria-hidden="true" />
          ) : (
            <Clock className="h-4 w-4 text-[var(--color-accent-700)]" aria-hidden="true" />
          )}
          <h3 className="text-[14px] font-semibold text-[var(--color-text-strong)]">
            {t("mailImport.run.title")}
          </h3>
        </div>
        <Badge tone={getRunStatusTone(run.status)}>{t(`mailImport.run.status.${run.status}`)}</Badge>
      </div>

      <p className="text-[13px] text-[var(--color-text-muted)]">{t(`mailImport.run.status.${run.status}`)}</p>

      {run.status === "PARTIAL" ? (
        <p
          role="alert"
          className="text-[12px] text-[var(--color-accent-900)] bg-[var(--color-accent-50)] p-2.5 rounded-[8px] border border-[var(--color-accent-200)]"
        >
          {t("mailImport.run.partial")}
        </p>
      ) : null}
    </Surface>
  );
}
