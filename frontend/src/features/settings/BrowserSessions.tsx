"use client";

import { useQuery } from "@tanstack/react-query";
import { Monitor } from "lucide-react";
import { useState } from "react";
import { Button } from "../../components/ui/button";
import { useI18n } from "../../components/i18n-provider";
import { useNotification } from "../../components/notification-provider";
import { extractErrorMessage } from "../../lib/api-error";
import { navigateToLogin } from "../../lib/bff-navigation";
import { clearQueryCache } from "../../lib/query-client";
import { settingsKeys } from "../../lib/query-keys";
import { ReauthCancelledError, useActionReauth } from "../reauth";
import { listBrowserSessions, revokeAllBrowserSessions, revokeBrowserSession } from "./api";
import type { BrowserSession } from "./model";

export function BrowserSessions({ variant = "card" }: { variant?: "card" | "flat" }) {
  const { lang, t } = useI18n();
  const notification = useNotification();
  const { run, reauthDialog } = useActionReauth();
  const [revoking, setRevoking] = useState<string | null>(null);
  const sessionQuery = useQuery({
    queryKey: [...settingsKeys.all, "sessions"],
    queryFn: ({ signal }) => listBrowserSessions(signal),
  });
  const sessions = sessionQuery.data ?? [];
  const dateFormat = new Intl.DateTimeFormat(lang, { dateStyle: "medium", timeStyle: "short" });

  async function signOut(session?: BrowserSession) {
    if (revoking) return;
    setRevoking(session?.deviceId ?? "all");
    try {
      if (session) {
        const result = await run((grantId) => revokeBrowserSession(session.deviceId, grantId));
        if (!result.revokedCurrentSession) {
          notification.success(t("browserSessions.signedOut"));
          await sessionQuery.refetch();
          return;
        }
      } else {
        await run(revokeAllBrowserSessions);
      }
      clearQueryCache();
      navigateToLogin();
    } catch (error) {
      if (!(error instanceof ReauthCancelledError)) notification.error(extractErrorMessage(error, t));
    } finally {
      setRevoking(null);
    }
  }

  return (
    <div className={variant === "flat" ? "space-y-3" : "space-y-3 px-4 py-3"}>
      {variant === "card" ? (
        <div className="flex items-center gap-3">
          <span className="inline-grid h-9 w-9 shrink-0 place-items-center rounded-[10px] bg-[var(--color-surface-muted)] text-[var(--color-text-muted)]">
            <Monitor className="h-4 w-4" aria-hidden="true" />
          </span>
          <h3 className="text-sm font-semibold text-[var(--color-text-strong)]">
            {t("browserSessions.title")}
          </h3>
        </div>
      ) : null}
      {sessionQuery.isPending && (
        <p className="body-sm" role="status">
          {t("common.loading")}
        </p>
      )}
      {sessionQuery.isError && (
        <div className="flex flex-wrap items-center justify-between gap-2">
          <p role="alert" className="body-sm text-[var(--color-error-800)]">
            {t("browserSessions.loadError")}
          </p>
          <Button type="button" variant="secondary" size="sm" onClick={() => void sessionQuery.refetch()}>
            {t("common.refresh")}
          </Button>
        </div>
      )}
      {sessionQuery.isSuccess && sessions.length === 0 && (
        <p className="body-sm text-[var(--color-text-muted)]">{t("browserSessions.empty")}</p>
      )}
      {sessions.length > 0 && (
        <>
          <ul className="divide-y divide-[var(--color-border-subtle)] rounded-[10px] border border-[var(--color-border-default)]">
            {sessions.map((session) => {
              const lastActive = Date.parse(session.lastActiveAt);
              const expiry = Math.min(
                Date.parse(session.idleExpiresAt),
                Date.parse(session.absoluteExpiresAt),
              );
              return (
                <li
                  key={session.deviceId}
                  className="flex flex-wrap items-center justify-between gap-2 px-3 py-3"
                >
                  <div className="min-w-0">
                    <p className="text-sm font-semibold text-[var(--color-text-strong)]">
                      {session.browserLabel}
                    </p>
                    <p className="body-sm text-[var(--color-text-muted)]">
                      {session.current && <>{t("browserSessions.current")} · </>}
                      {t(session.trusted ? "browserSessions.trusted" : "browserSessions.temporary")}
                    </p>
                    {Number.isFinite(lastActive) && (
                      <p className="text-xs text-[var(--color-text-muted)]">
                        {t("browserSessions.lastActive", { date: dateFormat.format(lastActive) })}
                      </p>
                    )}
                    {Number.isFinite(expiry) && (
                      <p className="text-xs text-[var(--color-text-muted)]">
                        {t("browserSessions.expires", { date: dateFormat.format(expiry) })}
                      </p>
                    )}
                  </div>
                  <Button
                    type="button"
                    variant="secondary"
                    size="sm"
                    disabled={revoking !== null}
                    loading={revoking === session.deviceId}
                    aria-label={t("browserSessions.signOutBrowser", { browser: session.browserLabel })}
                    onClick={() => void signOut(session)}
                  >
                    {t("browserSessions.signOut")}
                  </Button>
                </li>
              );
            })}
          </ul>
          <div className="flex justify-end">
            <Button
              type="button"
              variant="secondary"
              size="sm"
              disabled={revoking !== null}
              loading={revoking === "all"}
              onClick={() => void signOut()}
            >
              {t("browserSessions.signOutAll")}
            </Button>
          </div>
        </>
      )}
      {reauthDialog}
    </div>
  );
}
