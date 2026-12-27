"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { Mail, UserRound } from "lucide-react";
import Link from "next/link";
import { useState } from "react";
import { useForm } from "react-hook-form";
import type { z } from "zod";
import { Button } from "../../../components/ui/button";
import { useI18n } from "../../../components/i18n-provider";
import { useNotification } from "../../../components/notification-provider";
import { TextField } from "../../../components/ui/field";
import { extractErrorMessage } from "../../../lib/api-error";
import { profileFormSchema } from "../../../lib/form-schemas";
import type { Profile } from "../model";
import { useUpdateProfileMutation } from "../queries";
import { SettingsGroup, SettingsPaneHeader, SettingsRow } from "./SettingsLayout";

type ProfileFormValues = z.input<typeof profileFormSchema>;

export function AccountSettingsPanel({ profile }: { profile?: Profile }) {
  const { t } = useI18n();
  const notification = useNotification();
  const updateProfileMutation = useUpdateProfileMutation();
  const [profileError, setProfileError] = useState<string | null>(null);

  const form = useForm<ProfileFormValues>({
    resolver: zodResolver(profileFormSchema),
    defaultValues: { name: "" },
    values: profile?.name !== undefined ? { name: profile.name || "" } : undefined,
  });

  const displayName = profile?.name?.trim() || t("settingsPage.profileTitle");
  const initial = displayName.charAt(0).toUpperCase();

  const handleSubmit = async (data: ProfileFormValues) => {
    setProfileError(null);
    try {
      await updateProfileMutation.mutateAsync({ name: data.name.trim() });
      notification.success(t("profile.status.profileUpdated"));
    } catch (err: unknown) {
      const msg = extractErrorMessage(err, t) || t("profile.errors.updateProfile");
      setProfileError(msg);
      notification.error(msg);
    }
  };

  return (
    <div>
      <SettingsPaneHeader
        title={t("settingsPage.nav.account")}
        description={t("settingsPage.descriptions.account")}
      />

      <SettingsGroup title={t("settingsPage.profileTitle")}>
        <div className="flex items-center gap-3.5 pb-2">
          <span className="inline-flex h-11 w-11 shrink-0 items-center justify-center rounded-full bg-[var(--color-primary-800)] text-sm font-bold text-[var(--color-text-inverse)]">
            {profile?.name?.trim() ? initial : <UserRound className="h-5 w-5" aria-hidden="true" />}
          </span>
          <div className="min-w-0">
            <p className="truncate text-sm font-semibold text-[var(--color-text-strong)]">{displayName}</p>
            {profile?.email ? (
              <p className="mt-0.5 flex items-center gap-1.5 truncate text-xs text-[var(--color-text-muted)]">
                <Mail className="h-3.5 w-3.5 shrink-0" aria-hidden="true" />
                <span className="truncate">{profile.email}</span>
              </p>
            ) : null}
          </div>
        </div>

        <form onSubmit={form.handleSubmit(handleSubmit)} className="space-y-3 pt-1">
          <TextField
            label={t("profile.displayName")}
            placeholder={t("profile.displayNamePlaceholder")}
            error={form.formState.errors.name?.message || profileError || undefined}
            controlClassName="h-10 py-2 rounded-[10px]"
            {...form.register("name")}
          />
          <div className="flex items-center justify-between gap-3 pt-1">
            <Link
              href="/profile"
              className="text-xs font-medium text-[var(--color-primary-800)] hover:underline"
            >
              {t("settingsPage.manageProfile")}
            </Link>
            <Button type="submit" variant="primary" size="sm" loading={updateProfileMutation.isPending}>
              {t("common.save")}
            </Button>
          </div>
        </form>
      </SettingsGroup>

      {profile?.googleLinked ? (
        <SettingsGroup title={t("profile.googleLinkedHint")}>
          <SettingsRow
            title="Google"
            description={profile.email}
            control={
              <span className="inline-flex rounded-full bg-[var(--color-primary-50)] px-2.5 py-0.5 text-xs font-medium text-[var(--color-primary-800)]">
                {t("profile.googleLinkedHint")}
              </span>
            }
          />
        </SettingsGroup>
      ) : null}
    </div>
  );
}
