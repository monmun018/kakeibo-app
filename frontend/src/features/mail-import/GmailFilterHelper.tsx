"use client";

import { Check, ChevronDown, ChevronUp, Copy, Filter } from "lucide-react";
import { useState } from "react";
import { useI18n } from "../../components/i18n-provider";
import { useNotification } from "../../components/notification-provider";

const FILTER_FROM = "no-reply@mercari.jp";
const FILTER_SUBJECT = '"でお支払いがありました" OR "メルカードのご利用がありました"';
const FILTER_QUERY =
  'from:(no-reply@mercari.jp) subject:("でお支払いがありました" OR "メルカードのご利用がありました")';

export function GmailFilterHelper({ defaultExpanded = false }: { defaultExpanded?: boolean }) {
  const { t } = useI18n();
  const notification = useNotification();
  const [expanded, setExpanded] = useState(defaultExpanded);
  const [copiedKey, setCopiedKey] = useState<string | null>(null);

  const copyText = async (text: string, key: string) => {
    try {
      if (typeof navigator !== "undefined" && navigator.clipboard?.writeText) {
        await navigator.clipboard.writeText(text);
        setCopiedKey(key);
        notification.success(t("mailImport.onboarding.filterCopied"));
        setTimeout(() => setCopiedKey(null), 2000);
        return;
      }
      throw new Error("Clipboard unavailable");
    } catch {
      setCopiedKey(null);
      notification.error(t("mailImport.onboarding.copyFailed"));
    }
  };

  return (
    <div className="rounded-[14px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)] overflow-hidden">
      <button
        type="button"
        onClick={() => setExpanded(!expanded)}
        className="w-full px-4 py-3 flex items-center justify-between text-left hover:bg-[var(--color-surface-hover)] transition-colors"
        aria-expanded={expanded}
      >
        <div className="flex items-center gap-2">
          <Filter className="h-4 w-4 text-[var(--color-primary-600)]" aria-hidden="true" />
          <span className="text-[13px] font-bold text-[var(--color-text-strong)]">
            {t("mailImport.onboarding.filterHelpTitle")}
          </span>
        </div>
        {expanded ? (
          <ChevronUp className="h-4 w-4 text-[var(--color-text-muted)]" aria-hidden="true" />
        ) : (
          <ChevronDown className="h-4 w-4 text-[var(--color-text-muted)]" aria-hidden="true" />
        )}
      </button>

      {expanded ? (
        <div className="px-4 pb-4 pt-1 border-t border-[var(--color-border-subtle)] space-y-3">
          <p className="text-[12px] text-[var(--color-text-muted)]">
            {t("mailImport.onboarding.filterHelpDesc")}
          </p>

          {/* From field */}
          <div className="space-y-1">
            <div className="flex items-center justify-between">
              <span className="text-[11px] font-semibold uppercase tracking-wider text-[var(--color-text-muted)]">
                {t("mailImport.onboarding.filterFromLabel")}
              </span>
              <button
                type="button"
                onClick={() => void copyText(FILTER_FROM, "from")}
                className="text-[11px] font-medium text-[var(--color-primary-600)] hover:text-[var(--color-primary-800)] flex items-center gap-1 transition-colors"
              >
                {copiedKey === "from" ? (
                  <>
                    <Check className="h-3 w-3 text-[var(--color-success-600)]" aria-hidden="true" />
                    <span>{t("mailImport.onboarding.copied")}</span>
                  </>
                ) : (
                  <>
                    <Copy className="h-3 w-3" aria-hidden="true" />
                    <span>{t("mailImport.onboarding.copy")}</span>
                  </>
                )}
              </button>
            </div>
            <div className="rounded-[8px] bg-[var(--color-surface-default)] border border-[var(--color-border-subtle)] px-2.5 py-1.5 font-mono text-[12px] text-[var(--color-text-strong)] select-all">
              {FILTER_FROM}
            </div>
          </div>

          {/* Subject field */}
          <div className="space-y-1">
            <div className="flex items-center justify-between">
              <span className="text-[11px] font-semibold uppercase tracking-wider text-[var(--color-text-muted)]">
                {t("mailImport.onboarding.filterSubjectLabel")}
              </span>
              <button
                type="button"
                onClick={() => void copyText(FILTER_SUBJECT, "subject")}
                className="text-[11px] font-medium text-[var(--color-primary-600)] hover:text-[var(--color-primary-800)] flex items-center gap-1 transition-colors"
              >
                {copiedKey === "subject" ? (
                  <>
                    <Check className="h-3 w-3 text-[var(--color-success-600)]" aria-hidden="true" />
                    <span>{t("mailImport.onboarding.copied")}</span>
                  </>
                ) : (
                  <>
                    <Copy className="h-3 w-3" aria-hidden="true" />
                    <span>{t("mailImport.onboarding.copy")}</span>
                  </>
                )}
              </button>
            </div>
            <div className="rounded-[8px] bg-[var(--color-surface-default)] border border-[var(--color-border-subtle)] px-2.5 py-1.5 font-mono text-[12px] text-[var(--color-text-strong)] select-all">
              {FILTER_SUBJECT}
            </div>
          </div>

          {/* Full Search Query */}
          <div className="space-y-1">
            <div className="flex items-center justify-between">
              <span className="text-[11px] font-semibold uppercase tracking-wider text-[var(--color-text-muted)]">
                {t("mailImport.onboarding.filterQueryLabel")}
              </span>
              <button
                type="button"
                onClick={() => void copyText(FILTER_QUERY, "query")}
                className="text-[11px] font-medium text-[var(--color-primary-600)] hover:text-[var(--color-primary-800)] flex items-center gap-1 transition-colors"
              >
                {copiedKey === "query" ? (
                  <>
                    <Check className="h-3 w-3 text-[var(--color-success-600)]" aria-hidden="true" />
                    <span>{t("mailImport.onboarding.copied")}</span>
                  </>
                ) : (
                  <>
                    <Copy className="h-3 w-3" aria-hidden="true" />
                    <span>{t("mailImport.onboarding.copy")}</span>
                  </>
                )}
              </button>
            </div>
            <div className="rounded-[8px] bg-[var(--color-surface-default)] border border-[var(--color-border-subtle)] px-2.5 py-1.5 font-mono text-[11px] text-[var(--color-text-muted)] select-all break-all">
              {FILTER_QUERY}
            </div>
          </div>
        </div>
      ) : null}
    </div>
  );
}
