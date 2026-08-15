"use client";

import { useEffect, useState } from "react";
import { useI18n } from "../../components/i18n-provider";
import { ErrorState, LoadingState } from "../../components/ui/empty-state";
import { Surface } from "../../components/ui/surface";
import { getRun, listRuns, mailImportErrorMessage } from "./api";
import type { MailImportRun } from "./mail-import-types";

const terminal = new Set<MailImportRun["status"]>(["SUCCEEDED", "PARTIAL", "FAILED_PERMANENT", "TIMED_OUT"]);
export function MailImportRunPanel({ runId, history = false }: { runId?: string; history?: boolean }) {
  const { t } = useI18n();
  const [run, setRun] = useState<MailImportRun | null>(null);
  const [runs, setRuns] = useState<MailImportRun[]>([]);
  const [error, setError] = useState("");
  useEffect(() => {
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
        if (!status || terminal.has(status)) return;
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
  if (error) return <ErrorState variant="compact" title={error} />;
  if (history)
    return (
      <div className="space-y-3">
        {runs.map((item) => (
          <Surface key={item.id} padding="md">
            <p className="title-sm text-[var(--color-text-strong)]">
              {t(`mailImport.ranges.${item.range}`)} · {t(`mailImport.run.status.${item.status}`)}
            </p>
            <p className="body-sm mt-1 text-[var(--color-text-muted)]">{item.updatedAt}</p>
          </Surface>
        ))}
        {runs.length === 0 ? <LoadingState variant="compact" label={t("mailImport.history.empty")} /> : null}
      </div>
    );
  if (!run) return <LoadingState variant="compact" label={t("mailImport.run.loading")} />;
  return (
    <Surface padding="lg">
      <h2 className="headline-sm text-[var(--color-text-strong)]">{t("mailImport.run.title")}</h2>
      <p className="body-md mt-2 text-[var(--color-text-muted)]">
        {t(`mailImport.run.status.${run.status}`)}
      </p>
      {run.status === "PARTIAL" ? (
        <p role="alert" className="body-sm mt-3 text-[var(--color-accent-800)]">
          {t("mailImport.run.partial")}
        </p>
      ) : null}
    </Surface>
  );
}
