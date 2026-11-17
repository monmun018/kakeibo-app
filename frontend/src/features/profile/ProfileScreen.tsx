"use client";

import React, { useMemo, useState } from "react";
import { zodResolver } from "@hookform/resolvers/zod";
import { ChevronRight, KeyRound, Mail, ShieldCheck, UserRound } from "lucide-react";
import { useForm } from "react-hook-form";
import { z } from "zod";
import { useI18n } from "../../components/i18n-provider";
import { useNotification } from "../../components/notification-provider";
import { Skeleton } from "../../components/skeleton";
import { extractErrorMessage } from "../../lib/api-error";
import { navigateToLogin } from "../../lib/bff-navigation";
import { clearQueryCache } from "../../lib/query-client";
import { usePageHeader } from "../../hooks/use-page-header";
import { createPasswordFormSchema, profileFormSchema } from "../../lib/form-schemas";
import { ReauthCancelledError, useActionReauth } from "../reauth";
import { useUserProfile, useUpdateProfileMutation, useUpdatePasswordMutation } from "./queries";

type ProfileFormValues = z.input<typeof profileFormSchema>;
type PasswordFormValues = {
  currentPassword: string;
  newPassword: string;
};

/**
 * Formats an ISO date string into a user-friendly localized date string.
 */
function formatProfileDate(value?: string) {
  if (!value) return "—";
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return value;
  return date.toLocaleString();
}

/**
 * Profile management screen. Allows users to view and update their profile details
 * and manage their account password.
 */
export function ProfileScreen() {
  const { t } = useI18n();
  const notification = useNotification();
  const { run, reauthDialog } = useActionReauth();

  const { data: profile, isLoading: loadingProfile, error: profileQueryError } = useUserProfile();
  const updateProfileMutation = useUpdateProfileMutation();
  const updatePasswordMutation = useUpdatePasswordMutation();

  const [profileError, setProfileError] = useState<string | null>(null);
  const [passwordError, setPasswordError] = useState<string | null>(null);
  const [savingPassword, setSavingPassword] = useState(false);

  const isSettingPassword = Boolean(profile?.googleLinked && !profile?.hasPassword);
  const profileForm = useForm<ProfileFormValues>({
    resolver: zodResolver(profileFormSchema),
    defaultValues: { name: "" },
    values: profile?.name !== undefined ? { name: profile.name || "" } : undefined,
  });
  const passwordSchema = useMemo(
    () =>
      createPasswordFormSchema(!isSettingPassword, {
        currentPasswordRequired: t("apiErrors.validation.required"),
        newPasswordInvalid: t("profile.passwordHint"),
      }),
    [isSettingPassword, t],
  );
  const passwordForm = useForm<PasswordFormValues>({
    resolver: zodResolver(passwordSchema),
    defaultValues: { currentPassword: "", newPassword: "" },
  });

  usePageHeader(
    {
      title: t("nav.profile"),
    },
    [t],
  );

  const loadError = profileQueryError
    ? extractErrorMessage(profileQueryError, t) || t("profile.errors.load")
    : null;

  const savingProfile = updateProfileMutation.isPending;

  const handleProfileSubmit = async (data: ProfileFormValues) => {
    setProfileError(null);
    try {
      await updateProfileMutation.mutateAsync(data);
      notification.success(t("profile.status.profileUpdated"));
    } catch (err: unknown) {
      setProfileError(extractErrorMessage(err, t) || t("profile.errors.updateProfile"));
    }
  };

  const handlePasswordSubmit = async (data: PasswordFormValues) => {
    setPasswordError(null);
    setSavingPassword(true);
    try {
      const input = {
        currentPassword: isSettingPassword ? undefined : data.currentPassword,
        newPassword: data.newPassword,
      };
      await run((grantId) => updatePasswordMutation.mutateAsync({ input, grantId }), input.currentPassword);
      passwordForm.reset();
      clearQueryCache();
      navigateToLogin();
    } catch (err: unknown) {
      if (!(err instanceof ReauthCancelledError)) setPasswordError(extractErrorMessage(err, t) || t("profile.errors.updatePassword"));
    } finally {
      setSavingPassword(false);
    }
  };

  const profileBadge = profile?.googleLinked
    ? t("profile.googleLinkedHint")
    : profile?.hasPassword
      ? t("profile.changePassword")
      : t("profile.setPassword");
  const heroName = profile?.name?.trim() || profileForm.watch("name")?.trim() || t("profile.userProfile");
  const heroEmail = profile?.email?.trim() || "user@example.com";

  return (
    <div className="mx-auto max-w-[760px] space-y-5">
      {reauthDialog}
      {loadError && (
        <div className="body-md rounded-[14px] border border-rose-200 bg-rose-50 px-4 py-3 text-rose-700">
          {loadError}
        </div>
      )}

      <section className="rounded-[16px] bg-[var(--color-primary-900)] px-5 py-5 text-[var(--color-text-inverse)] shadow-[0_10px_28px_rgba(18,97,79,0.2)]">
        <div className="flex items-center gap-4">
          <div className="inline-flex h-14 w-14 shrink-0 items-center justify-center rounded-full border-2 border-white/30 bg-white/15 text-lg font-extrabold">
            {heroName.slice(0, 1).toUpperCase()}
          </div>
          <div className="min-w-0 flex-1">
            <p className="headline-sm truncate text-[var(--color-text-inverse)]">{heroName}</p>
            <p className="body-sm mt-1 truncate text-[var(--color-text-inverse)]/76">{heroEmail}</p>
            <span className="label-md mt-2 inline-flex rounded-full bg-white/14 px-3 py-1 text-[var(--color-text-inverse)]/88">
              {profileBadge}
            </span>
          </div>
          <button
            type="button"
            onClick={() =>
              document
                .getElementById("profile-display-name")
                ?.scrollIntoView({ behavior: "smooth", block: "center" })
            }
            className="label-lg inline-flex rounded-[10px] border border-white/30 px-3 py-2 text-[var(--color-text-inverse)] transition hover:bg-white/10"
          >
            {t("profile.saveProfile")}
          </button>
        </div>
      </section>

      <section>
        <p className="eyebrow-label px-1">{t("profile.info")}</p>
        <div className="app-section-card mt-2 overflow-hidden">
          <form onSubmit={profileForm.handleSubmit(handleProfileSubmit)}>
            <div className="flex items-center gap-3 border-b border-[var(--color-border-subtle)] px-4 py-3">
              <div className="inline-flex h-8 w-8 items-center justify-center rounded-[10px] bg-[var(--color-surface-muted)] text-[var(--color-text-muted)]">
                <Mail className="h-4 w-4" />
              </div>
              <div className="min-w-0 flex-1">
                <p className="title-sm text-[var(--color-text-base)]">{t("profile.email")}</p>
                <div className="body-sm mt-0.5 text-[var(--color-text-muted)]">
                  {loadingProfile ? <Skeleton className="h-4 w-40" /> : profile?.email || "—"}
                </div>
              </div>
            </div>

            <div className="border-b border-[var(--color-border-subtle)] px-4 py-3">
              <div className="flex items-start gap-3">
                <div className="inline-flex h-8 w-8 items-center justify-center rounded-[10px] bg-[var(--color-surface-muted)] text-[var(--color-text-muted)]">
                  <UserRound className="h-4 w-4" />
                </div>
                <div className="min-w-0 flex-1">
                  <label
                    htmlFor="profile-display-name"
                    className="title-sm block text-[var(--color-text-base)]"
                  >
                    {t("profile.displayName")}
                  </label>
                  <input
                    id="profile-display-name"
                    {...profileForm.register("name")}
                    placeholder={t("profile.displayNamePlaceholder")}
                    aria-invalid={profileForm.formState.errors.name ? "true" : undefined}
                    className="body-md mt-2 w-full rounded-[10px] border border-[var(--color-border-default)] bg-[var(--color-surface-muted)] px-3 py-2.5 text-slate-900 outline-none transition focus:border-[var(--color-primary-500)] focus:ring-4 focus:ring-[var(--focus-ring)]"
                  />
                  {profileForm.formState.errors.name ? (
                    <p className="body-sm mt-2 text-rose-700" role="alert">
                      {profileForm.formState.errors.name.message}
                    </p>
                  ) : null}
                  <p className="body-sm mt-2 text-[var(--color-text-muted)]">
                    {t("profile.displayNameHint")}
                  </p>
                </div>
              </div>
            </div>

            <div className="grid gap-2 px-4 py-3 sm:grid-cols-2">
              <div className="rounded-[10px] bg-[var(--color-surface-muted)] px-3 py-2.5">
                <p className="eyebrow-label">{t("profile.createdAt")}</p>
                <div className="body-md mt-1 text-[var(--color-text-base)]">
                  {loadingProfile ? <Skeleton className="h-4 w-24" /> : formatProfileDate(profile?.createdAt)}
                </div>
              </div>
              <div className="rounded-[10px] bg-[var(--color-surface-muted)] px-3 py-2.5">
                <p className="eyebrow-label">{t("profile.updatedAt")}</p>
                <div className="body-md mt-1 text-[var(--color-text-base)]">
                  {loadingProfile ? <Skeleton className="h-4 w-24" /> : formatProfileDate(profile?.updatedAt)}
                </div>
              </div>
            </div>

            {profileError ? (
              <div className="body-md mx-4 mb-3 rounded-[10px] border border-rose-200 bg-rose-50 px-3 py-2 text-rose-700">
                {profileError}
              </div>
            ) : null}

            <div className="flex justify-end px-4 pb-4">
              <button
                type="submit"
                disabled={savingProfile}
                className="label-lg rounded-[10px] bg-[var(--color-primary-800)] px-4 py-2.5 text-[var(--color-text-inverse)] shadow-[var(--shadow-button-primary)] transition hover:bg-[var(--color-primary-900)] disabled:cursor-not-allowed disabled:opacity-70"
              >
                {savingProfile ? t("common.loading") : t("profile.saveProfile")}
              </button>
            </div>
          </form>
        </div>
      </section>

      <section>
        <p className="eyebrow-label px-1">{t("profile.security")}</p>
        <div className="app-section-card mt-2 overflow-hidden">
          <div className="flex items-center gap-3 border-b border-[var(--color-border-subtle)] px-4 py-3">
            <div className="inline-flex h-8 w-8 items-center justify-center rounded-[10px] bg-[var(--color-surface-muted)] text-[var(--color-text-muted)]">
              <ShieldCheck className="h-4 w-4" />
            </div>
            <div className="min-w-0 flex-1">
              <h2 className="title-sm text-[var(--color-text-base)]">
                {isSettingPassword ? t("profile.setPassword") : t("profile.changePassword")}
              </h2>
              <p className="body-sm mt-0.5 text-[var(--color-text-muted)]">
                {profile?.googleLinked ? t("profile.googleLinkedHint") : t("profile.passwordHint")}
              </p>
            </div>
            <ChevronRight className="h-4 w-4 text-[var(--color-text-muted)]" />
          </div>

          <form className="px-4 py-3" onSubmit={passwordForm.handleSubmit(handlePasswordSubmit)}>
            {profile?.googleLinked ? (
              <div className="body-md mb-3 rounded-[10px] border border-sky-100 bg-sky-50 px-3 py-2 text-sky-700">
                {isSettingPassword ? t("profile.googleOnlyHint") : t("profile.googleLinkedHint")}
              </div>
            ) : null}

            {!isSettingPassword ? (
              <label className="block">
                <span className="title-sm text-slate-700">{t("profile.currentPassword")}</span>
                <div className="mt-2 flex items-center gap-3 rounded-[10px] border border-[var(--color-border-default)] bg-[var(--color-surface-muted)] px-3 py-2.5">
                  <KeyRound className="h-4 w-4 text-[var(--color-text-muted)]" />
                  <input
                    type="password"
                    {...passwordForm.register("currentPassword")}
                    aria-invalid={passwordForm.formState.errors.currentPassword ? "true" : undefined}
                    autoComplete="current-password"
                    className="body-md min-w-0 flex-1 bg-transparent text-slate-900 outline-none"
                  />
                </div>
                {passwordForm.formState.errors.currentPassword ? (
                  <p className="body-sm mt-2 text-rose-700" role="alert">
                    {passwordForm.formState.errors.currentPassword.message}
                  </p>
                ) : null}
              </label>
            ) : null}

            <label className="mt-3 block">
              <span className="title-sm text-slate-700">{t("profile.newPassword")}</span>
              <div className="mt-2 flex items-center gap-3 rounded-[10px] border border-[var(--color-border-default)] bg-[var(--color-surface-muted)] px-3 py-2.5">
                <KeyRound className="h-4 w-4 text-[var(--color-text-muted)]" />
                <input
                  type="password"
                  {...passwordForm.register("newPassword")}
                  aria-invalid={passwordForm.formState.errors.newPassword ? "true" : undefined}
                  autoComplete="new-password"
                  className="body-md min-w-0 flex-1 bg-transparent text-slate-900 outline-none"
                />
              </div>
              <p className="body-sm mt-2 text-slate-500">{t("profile.passwordHint")}</p>
              {passwordForm.formState.errors.newPassword ? (
                <p className="body-sm mt-2 text-rose-700" role="alert">
                  {passwordForm.formState.errors.newPassword.message}
                </p>
              ) : null}
            </label>

            {passwordError ? (
              <div className="body-md mt-3 rounded-[10px] border border-rose-200 bg-rose-50 px-3 py-2 text-rose-700">
                {passwordError}
              </div>
            ) : null}

            <div className="mt-4 flex flex-wrap items-center justify-end gap-3">
              <p className="body-sm mr-auto text-[var(--color-text-muted)]">{t("profile.passwordChangeSignsOut")}</p>
              <button
                type="submit"
                disabled={savingPassword}
                className="label-lg rounded-[10px] border border-[var(--color-border-default)] bg-[var(--color-text-strong)] px-4 py-2.5 text-white shadow-[var(--shadow-soft)] transition hover:opacity-95 disabled:cursor-not-allowed disabled:opacity-70"
              >
                {savingPassword
                  ? t("common.loading")
                  : isSettingPassword
                    ? t("profile.setPasswordAction")
                    : t("profile.updatePassword")}
              </button>
            </div>
          </form>
        </div>
      </section>
    </div>
  );
}
