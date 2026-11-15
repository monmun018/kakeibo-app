"use client";

import { Button } from "../../../components/button";
import { useI18n } from "../../../components/i18n-provider";
import { Badge } from "../../../components/ui/badge";
import { Surface } from "../../../components/ui/surface";
import { formatMailDateTime, getMailRunStatusTone } from "../mail-import-format";
import type { MailImportRun } from "../mail-import-types";

/**
 * Mobile-only mail import run history card stack without mounting desktop table markup.
 */
export function MailHistoryMobileCards({
  items,
  locale,
  onSelectRun,
}: {
  items: MailImportRun[];
  locale: string;
  onSelectRun: (run: MailImportRun) => void;
}) {
  const { t } = useI18n();

  return (
    <div data-layout="mail-history-mobile-cards" className="grid gap-3">
      {items.map((item) => (
        <Surface key={item.id} padding="md" className="border border-[var(--color-border-subtle)] space-y-3">
          <div className="flex items-start justify-between gap-2">
            <div>
              <span className="text-[13px] font-semibold text-[var(--color-text-strong)] block">
                {t(`mailImport.ranges.${item.range}`)}
              </span>
              <span className="font-mono text-[12px] text-[var(--color-text-muted)] block mt-0.5">
                {item.id}
              </span>
            </div>
            <Badge tone={getMailRunStatusTone(item.status)}>
              {t(`mailImport.run.status.${item.status}`)}
            </Badge>
          </div>

          <div className="grid grid-cols-2 gap-2 pt-2 border-t border-[var(--color-border-subtle)] text-[12px]">
            <div>
              <span className="text-[var(--color-text-muted)] block">
                {t("mailImport.history.startedAt")}
              </span>
              <span className="text-[var(--color-text-strong)]">
                {formatMailDateTime(item.createdAt, locale)}
              </span>
            </div>
            <div>
              <span className="text-[var(--color-text-muted)] block">
                {t("mailImport.history.attempts")}
              </span>
              <span className="text-[var(--color-text-strong)] font-mono">{item.attemptCount}</span>
            </div>
          </div>

          <div className="pt-2 border-t border-[var(--color-border-subtle)] flex justify-end">
            <Button
              size="sm"
              variant="secondary"
              onClick={() => onSelectRun(item)}
              className="h-8 px-3 text-[12px]"
            >
              {t("mailImport.history.viewDetail")}
            </Button>
          </div>
        </Surface>
      ))}
    </div>
  );
}
