"use client";

import { Dialog } from "@headlessui/react";
import { useCallback, useRef, useState, useSyncExternalStore, type FormEvent } from "react";
import { Button } from "../../components/ui/button";
import { useI18n } from "../../components/i18n-provider";
import { ApiRequestError, extractErrorMessage } from "../../lib/api-error";
import {
  readActionChallenge,
  sendReauthCode,
  verifyReauth,
  type ActionChallenge,
  type EmailChallenge,
} from "./api";

export class ReauthCancelledError extends Error {}

export function useActionReauth() {
  const { t } = useI18n();
  const [challenge, setChallenge] = useState<ActionChallenge | null>(null);
  const resolveChallenge = useRef<((grantId?: string) => void) | null>(null);
  const active = useRef(false);
  const subscribe = useCallback(() => {
    active.current = true;
    return () => {
      active.current = false;
      resolveChallenge.current?.();
      resolveChallenge.current = null;
    };
  }, []);
  useSyncExternalStore(
    subscribe,
    () => null,
    () => null,
  );

  function finishChallenge(grantId?: string) {
    resolveChallenge.current?.(grantId);
    resolveChallenge.current = null;
    setChallenge(null);
  }

  async function run<T>(operation: (grantId?: string) => Promise<T>, currentPassword?: string): Promise<T> {
    if (resolveChallenge.current) throw new ReauthCancelledError();
    try {
      return await operation();
    } catch (error) {
      const next = readActionChallenge(error);
      if (!next) throw error;
      if (!active.current) throw new ReauthCancelledError();
      const scope = { action: next.action, target: next.target };
      if (currentPassword && next.action === "CHANGE_PASSWORD" && next.method === "PASSWORD") {
        const grantId = await verifyReauth(t, scope, { currentPassword });
        if (!active.current) throw new ReauthCancelledError();
        return operation(grantId);
      }
      if (resolveChallenge.current) throw new ReauthCancelledError();
      const grantId = await new Promise<string | undefined>((resolve) => {
        resolveChallenge.current = resolve;
        setChallenge(next);
      });
      if (!grantId) throw new ReauthCancelledError();
      return operation(grantId);
    }
  }

  const reauthDialog = challenge ? (
    <ReauthDialog challenge={challenge} onCancel={() => finishChallenge()} onVerified={finishChallenge} />
  ) : null;

  return { run, reauthDialog };
}

function ReauthDialog({
  challenge,
  onCancel,
  onVerified,
}: {
  challenge: ActionChallenge;
  onCancel: () => void;
  onVerified: (grantId: string) => void;
}) {
  const { t } = useI18n();
  const [credential, setCredential] = useState("");
  const [busy, setBusy] = useState(false);
  const [errorMessage, setErrorMessage] = useState("");
  const [email, setEmail] = useState<EmailChallenge | null>(null);
  const [resendAt, setResendAt] = useState(0);
  const lock = useRef(false);
  const passwordMethod = challenge.method === "PASSWORD";
  const scope = { action: challenge.action, target: challenge.target };

  const subscribeToResendTime = useCallback(
    (notify: () => void) => {
      if (resendAt <= Date.now()) return () => {};
      const timer = window.setTimeout(notify, resendAt - Date.now());
      return () => window.clearTimeout(timer);
    },
    [resendAt],
  );
  const resendBlocked = useSyncExternalStore(
    subscribeToResendTime,
    () => resendAt > Date.now(),
    () => false,
  );

  async function sendCode() {
    if (lock.current || resendBlocked) return;
    lock.current = true;
    setBusy(true);
    setErrorMessage("");
    try {
      const issued = await sendReauthCode(t, scope);
      setEmail(issued);
      setResendAt(Date.parse(issued.resendAvailableAt) || 0);
      setCredential("");
    } catch (error) {
      setErrorMessage(extractErrorMessage(error, t));
    } finally {
      lock.current = false;
      setBusy(false);
    }
  }

  async function verify(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (lock.current || (passwordMethod ? !credential : !email || !/^\d{6}$/.test(credential))) return;
    lock.current = true;
    setBusy(true);
    setErrorMessage("");
    try {
      const grantId = await verifyReauth(
        t,
        scope,
        passwordMethod ? { currentPassword: credential } : { code: credential },
      );
      onVerified(grantId);
    } catch (error) {
      if (
        error instanceof ApiRequestError &&
        (error.code === "REAUTH_CHALLENGE_EXPIRED" || error.code === "REAUTH_CHALLENGE_EXHAUSTED")
      ) {
        setEmail(null);
        setCredential("");
      }
      setErrorMessage(extractErrorMessage(error, t));
    } finally {
      lock.current = false;
      setBusy(false);
    }
  }

  const actionKey = `reauth.actions.${challenge.action}`;
  const actionDescription = t(actionKey);
  return (
    <Dialog
      open
      onClose={() => {
        if (!lock.current) onCancel();
      }}
      className="relative z-[60]"
    >
      <div className="fixed inset-0 bg-black/40" aria-hidden="true" />
      <div className="fixed inset-0 flex items-end justify-center overflow-y-auto p-4 sm:items-center">
        <Dialog.Panel className="w-full max-w-md rounded-[18px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] p-5 shadow-[var(--shadow-raised)]">
          <Dialog.Title className="headline-sm text-[var(--color-text-strong)]">
            {t("reauth.title")}
          </Dialog.Title>
          <Dialog.Description className="body-md mt-2 text-[var(--color-text-muted)]">
            {actionDescription === actionKey ? t("reauth.description") : actionDescription}
          </Dialog.Description>
          <form onSubmit={verify} className="mt-4 space-y-4">
            {!passwordMethod && (
              <div className="space-y-2">
                <p className="body-sm text-[var(--color-text-muted)]" aria-live="polite">
                  {email ? t("reauth.codeSent", { email: email.emailHint }) : t("reauth.emailDescription")}
                </p>
                <Button
                  type="button"
                  variant="secondary"
                  size="sm"
                  disabled={busy || resendBlocked}
                  onClick={sendCode}
                >
                  {email ? t("reauth.resendCode") : t("reauth.sendCode")}
                </Button>
              </div>
            )}
            {(passwordMethod || email) && (
              <label className="block text-sm font-medium text-[var(--color-text-strong)]">
                {passwordMethod ? t("profile.currentPassword") : t("reauth.codeLabel")}
                <input
                  data-autofocus
                  type={passwordMethod ? "password" : "text"}
                  autoComplete={passwordMethod ? "current-password" : "one-time-code"}
                  inputMode={passwordMethod ? undefined : "numeric"}
                  maxLength={passwordMethod ? undefined : 6}
                  value={credential}
                  disabled={busy}
                  onChange={(event) => setCredential(event.target.value)}
                  className="mt-2 block w-full rounded-[10px] border border-[var(--color-border-default)] bg-[var(--color-surface-muted)] px-3 py-2.5"
                  required
                />
              </label>
            )}
            {errorMessage && (
              <p role="alert" className="body-sm text-[var(--color-error-800)]">
                {errorMessage}
              </p>
            )}
            <div className="flex flex-wrap justify-end gap-2">
              <Button type="button" variant="ghost" onClick={onCancel} disabled={busy}>
                {t("common.cancel")}
              </Button>
              {(passwordMethod || email) && (
                <Button
                  type="submit"
                  loading={busy}
                  disabled={passwordMethod ? !credential : !/^\d{6}$/.test(credential)}
                >
                  {t("reauth.verify")}
                </Button>
              )}
            </div>
          </form>
        </Dialog.Panel>
      </div>
    </Dialog>
  );
}
