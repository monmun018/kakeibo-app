"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useMemo, useState } from "react";
import { useForm } from "react-hook-form";
import { Button } from "../../../components/ui/button";
import { useI18n } from "../../../components/i18n-provider";
import { TextField } from "../../../components/ui/field";
import { extractErrorMessage } from "../../../lib/api-error";
import { navigateToLogin } from "../../../lib/bff-navigation";
import { createPasswordFormSchema } from "../../../lib/form-schemas";
import { clearQueryCache } from "../../../lib/query-client";
import { ReauthCancelledError, useActionReauth } from "../../reauth";
import { BrowserSessions } from "../BrowserSessions";
import type { Profile } from "../model";
import { useUpdatePasswordMutation } from "../queries";
import { SettingsGroup, SettingsPaneHeader, SettingsRow } from "./SettingsLayout";

type PasswordFormValues = {
  currentPassword: string;
  newPassword: string;
};

export function SecuritySettingsPanel({ profile }: { profile?: Profile }) {
  const { t } = useI18n();
  const { run, reauthDialog } = useActionReauth();
  const updatePasswordMutation = useUpdatePasswordMutation();
  const [passwordError, setPasswordError] = useState<string | null>(null);
  const [savingPassword, setSavingPassword] = useState(false);

  const isSettingPassword = Boolean(profile?.googleLinked && !profile?.hasPassword);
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
      if (!(err instanceof ReauthCancelledError)) {
        setPasswordError(extractErrorMessage(err, t) || t("profile.errors.updatePassword"));
      }
    } finally {
      setSavingPassword(false);
    }
  };

  return (
    <div>
      <SettingsPaneHeader
        title={t("settingsPage.nav.security")}
        description={t("settingsPage.descriptions.security")}
      />

      <SettingsGroup title={isSettingPassword ? t("profile.setPassword") : t("settingsPage.changePassword")}>
        <form onSubmit={passwordForm.handleSubmit(handlePasswordSubmit)} className="space-y-3">
          {!isSettingPassword ? (
            <TextField
              type="password"
              autoComplete="current-password"
              label={t("profile.currentPassword")}
              error={passwordForm.formState.errors.currentPassword?.message}
              controlClassName="h-10 py-2 rounded-[10px]"
              {...passwordForm.register("currentPassword")}
            />
          ) : null}
          <TextField
            type="password"
            autoComplete="new-password"
            label={t("profile.newPassword")}
            helperText={t("profile.passwordHint")}
            error={passwordForm.formState.errors.newPassword?.message}
            controlClassName="h-10 py-2 rounded-[10px]"
            {...passwordForm.register("newPassword")}
          />
          {passwordError ? (
            <p role="alert" className="text-xs font-medium text-[var(--color-error-800)]">
              {passwordError}
            </p>
          ) : null}
          <div className="flex justify-end pt-1">
            <Button type="submit" variant="primary" size="sm" loading={savingPassword}>
              {isSettingPassword ? t("profile.setPassword") : t("settingsPage.changePassword")}
            </Button>
          </div>
        </form>
      </SettingsGroup>

      <SettingsGroup title={t("browserSessions.title")}>
        <BrowserSessions variant="flat" />
      </SettingsGroup>

      <SettingsGroup title={t("settingsPage.sections.security")}>
        <SettingsRow
          title={t("settingsPage.twoFactor")}
          comingSoon
          comingSoonLabel={t("settingsPage.comingSoonBadge")}
        />
        <SettingsRow
          title={t("settingsPage.appLock")}
          comingSoon
          comingSoonLabel={t("settingsPage.comingSoonBadge")}
        />
      </SettingsGroup>

      {reauthDialog}
    </div>
  );
}
