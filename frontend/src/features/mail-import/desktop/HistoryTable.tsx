"use client";

import { Button } from "../../../components/ui/button";
import { useI18n } from "../../../components/i18n-provider";
import { Badge } from "../../../components/ui/badge";
import { formatMailDateTime, getMailRunStatusTone } from "../mail-import-format";
import type { MailImportRun } from "../mail-import-types";

/**
 * PC-only mail import run history table without responsive mobile card duplication.
 */
export function MailHistoryDesktopTable({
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
    <div data-layout="mail-history-desktop-table" className="overflow-x-auto">
      <table className="w-full text-left">
        <thead className="body-sm border-b border-[var(--color-border-default)] text-[var(--color-text-muted)]">
          <tr>
            <th className="py-2.5">{t("mailImport.history.runId")}</th>
            <th className="py-2.5">{t("mailImport.history.range")}</th>
            <th className="py-2.5">{t("mailImport.history.status")}</th>
            <th className="py-2.5">{t("mailImport.history.attempts")}</th>
            <th className="py-2.5">{t("mailImport.history.startedAt")}</th>
            <th className="py-2.5">{t("mailImport.history.updatedAt")}</th>
            <th className="py-2.5 text-right">{t("mailImport.queue.actions")}</th>
          </tr>
        </thead>
        <tbody className="divide-y divide-[var(--color-border-subtle)]">
          {items.map((item) => (
            <tr
              key={item.id}
              className="body-sm text-[var(--color-text-base)] hover:bg-[var(--color-surface-muted)]/50 transition-colors"
            >
              <td className="py-3 font-mono text-[13px] text-[var(--color-text-strong)]">{item.id}</td>
              <td className="py-3 text-[13px]">{t(`mailImport.ranges.${item.range}`)}</td>
              <td className="py-3">
                <Badge tone={getMailRunStatusTone(item.status)}>
                  {t(`mailImport.run.status.${item.status}`)}
                </Badge>
              </td>
              <td className="py-3 text-[13px] tabular-nums font-mono">{item.attemptCount}</td>
              <td className="py-3 text-[var(--color-text-muted)] text-[13px]">
                {formatMailDateTime(item.createdAt, locale)}
              </td>
              <td className="py-3 text-[var(--color-text-muted)] text-[13px]">
                {formatMailDateTime(item.updatedAt, locale)}
              </td>
              <td className="py-3 text-right">
                <Button
                  size="sm"
                  variant="secondary"
                  onClick={() => onSelectRun(item)}
                  className="h-8 px-2.5 text-[12px]"
                >
                  {t("mailImport.history.viewDetail")}
                </Button>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}
