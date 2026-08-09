"use client";

import { useCallback, useEffect, useState } from "react";
import { Button } from "../../components/button";
import { useI18n } from "../../components/i18n-provider";
import { useNotification } from "../../components/notification-provider";
import { ErrorState, LoadingState } from "../../components/ui/empty-state";
import { Surface } from "../../components/ui/surface";
import { checkVerification, createConnection, createRun, getConnection, mailImportErrorMessage, openVerification, setupComplete } from "./api";
import type { MailImportConnection, MailImportRange } from "./mail-import-types";
import { MailImportRunPanel } from "./MailImportRunPanel";

export function MailImportOnboarding() {
  const { t } = useI18n();
  const notification = useNotification();
  const [connection, setConnection] = useState<MailImportConnection | null>(null);
  const [range, setRange] = useState<MailImportRange>("2w");
  const [runId, setRunId] = useState<string | null>(null);
  const [verificationSessionId, setVerificationSessionId] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const load = useCallback(async () => {
    setLoading(true); setError("");
    try { setConnection(await getConnection()); } catch (reason) { setError(mailImportErrorMessage(reason, t, "mailImport.errors.connection")); }
    finally { setLoading(false); }
  }, [t]);
  useEffect(() => { void load(); }, [load]);
  const perform = async (operation: () => Promise<void>) => { setBusy(true); setError(""); try { await operation(); } catch (reason) { setError(mailImportErrorMessage(reason, t, "mailImport.errors.connection")); } finally { setBusy(false); } };
  if (loading) return <LoadingState label={t("mailImport.onboarding.loading")} />;
  if (!connection) return <ErrorState title={error || t("mailImport.errors.connection")} action={<Button onClick={() => void load()}>{t("common.refresh")}</Button>} />;
  const readyToOpen = connection.status === "VERIFICATION_READY" && verificationSessionId !== null;
  const canCompleteSetup = connection.status === "VERIFICATION_OPENED";
  const canStartRun = connection.status === "SETUP_READY" || connection.status === "ACTIVE";
  return <div className="space-y-4"><Surface padding="lg"><p className="eyebrow-label text-[var(--color-text-muted)]">{t("mailImport.onboarding.eyebrow")}</p><h2 className="headline-md mt-2 text-[var(--color-text-strong)]">{t("mailImport.onboarding.title")}</h2><p className="body-md mt-2 text-[var(--color-text-muted)]">{t("mailImport.onboarding.forwarding", { address: connection.forwardingAddress })}</p><p className="body-sm mt-2 text-[var(--color-text-muted)]">{t(`mailImport.connectionStatus.${connection.status}`)}</p>{error ? <p role="alert" className="body-sm mt-4 text-[var(--color-error-800)]">{error}</p> : null}<div className="mt-5 flex flex-wrap gap-2"><Button variant="secondary" loading={busy} onClick={() => void perform(async () => { setConnection(await createConnection()); setVerificationSessionId(null); })}>{t("mailImport.onboarding.createConnection")}</Button><Button loading={busy} onClick={() => void perform(async () => { const result = await checkVerification(); setVerificationSessionId(result.ready && result.status === "VERIFICATION_READY" ? result.sessionId : null); setConnection((current) => current ? { ...current, status: result.status } : current); })}>{t("mailImport.onboarding.checkVerification")}</Button>{readyToOpen ? <Button variant="secondary" loading={busy} onClick={() => void perform(async () => { const redirect = await openVerification(verificationSessionId); if (!redirect.redirectPath.startsWith("/api/")) throw { code: "INVALID_REDIRECT" }; window.location.assign(redirect.redirectPath); })}>{t("mailImport.onboarding.openVerification")}</Button> : null}{canCompleteSetup ? <Button loading={busy} onClick={() => void perform(async () => { await setupComplete(); await load(); })}>{t("mailImport.onboarding.completeSetup")}</Button> : null}</div></Surface><Surface padding="lg"><h2 className="headline-sm text-[var(--color-text-strong)]">{t("mailImport.onboarding.runTitle")}</h2><label className="body-sm mt-4 block text-[var(--color-text-muted)]">{t("mailImport.onboarding.range")}<select value={range} onChange={(event) => setRange(event.target.value as MailImportRange)} className="mt-2 h-11 w-full rounded-[12px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 text-[var(--color-text-strong)]"><option value="2w">{t("mailImport.ranges.2w")}</option><option value="1m">{t("mailImport.ranges.1m")}</option><option value="3m">{t("mailImport.ranges.3m")}</option></select></label>{!canStartRun ? <p className="body-sm mt-3 text-[var(--color-text-muted)]">{t("mailImport.onboarding.runUnavailable")}</p> : null}<Button className="mt-4" disabled={!canStartRun} loading={busy} onClick={() => void perform(async () => { const result = await createRun(range); setRunId(result.runId); notification.success(t("mailImport.onboarding.runStarted")); })}>{t("mailImport.onboarding.startRun")}</Button></Surface>{runId ? <MailImportRunPanel runId={runId} /> : null}</div>;
}
