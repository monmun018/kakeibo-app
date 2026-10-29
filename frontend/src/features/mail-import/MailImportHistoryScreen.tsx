"use client";

import { Dialog, Transition } from "@headlessui/react";
import { useQuery } from "@tanstack/react-query";
import { History, Mail, X } from "lucide-react";
import Link from "next/link";
import { Fragment, useCallback, useState } from "react";
import { Button } from "../../components/button";
import { useI18n } from "../../components/i18n-provider";
import { ProtectedShell } from "../../components/protected-shell";
import { Badge } from "../../components/ui/badge";
import { EmptyState, ErrorState, LoadingState } from "../../components/ui/empty-state";
import { PageHeader } from "../../components/ui/page-header";
import { Surface } from "../../components/ui/surface";
import { useSafeQueryClient } from "../../lib/query-client";
import { listRuns, mailImportErrorMessage } from "./api";
import type { MailImportRun } from "./mail-import-types";

function getRunStatusTone(
  status: MailImportRun["status"],
): "success" | "warning" | "error" | "info" | "neutral" {
  if (status === "SUCCEEDED") return "success";
  if (status === "PARTIAL") return "warning";
  if (status === "FAILED_PERMANENT" || status === "TIMED_OUT") return "error";
  if (status === "FAILED_RETRYABLE") return "warning";
  if (status === "RUNNING") return "info";
  return "neutral";
}

function formatDateTime(value: string, locale: string): string {
  if (!value) return "—";
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return value;
  return date.toLocaleString(locale);
}

export type MailImportHistoryScreenProps = {
  embedded?: boolean;
};

export function MailImportHistoryScreen({ embedded = false }: MailImportHistoryScreenProps = {}) {
  const { lang, t } = useI18n();
  const queryClient = useSafeQueryClient();
  const locale = lang === "ja" ? "ja-JP" : lang === "vi" ? "vi-VN" : "en-US";
  const [items, setItems] = useState<MailImportRun[]>([]);
  const [page, setPage] = useState(0);
  const [size] = useState(20);
  const [hasNextPage, setHasNextPage] = useState(false);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [selectedRun, setSelectedRun] = useState<MailImportRun | null>(null);

  const loadHistory = useCallback(
    async (targetPage: number) => {
      setLoading(true);
      setError("");
      try {
        const response = await listRuns(targetPage, size);
        const nextItems = response.items || [];
        if (targetPage > 0 && nextItems.length === 0) {
          setHasNextPage(false);
          return;
        }
        setItems(nextItems);
        setPage(targetPage);
        setHasNextPage(nextItems.length === size);
      } catch (reason) {
        setError(mailImportErrorMessage(reason, t, "mailImport.errors.run"));
      } finally {
        setLoading(false);
      }
    },
    [size, t],
  );

  useQuery(
    {
      queryKey: ["mail-import", "history-init"],
      queryFn: async () => {
        await loadHistory(0);
        return null;
      },
      staleTime: 0,
    },
    queryClient,
  );

  const content = (
    <>
      <div className="space-y-4">
        {error && items.length > 0 ? (
          <ErrorState
            variant="compact"
            title={error}
            action={
              <Button variant="secondary" onClick={() => void loadHistory(page)}>
                {t("common.refresh")}
              </Button>
            }
          />
        ) : null}
        {loading && items.length === 0 ? (
          <LoadingState label={t("common.loading")} />
        ) : error && items.length === 0 ? (
          <ErrorState
            title={error}
            action={
              <Button variant="secondary" onClick={() => void loadHistory(page)}>
                {t("common.refresh")}
              </Button>
            }
          />
        ) : items.length === 0 ? (
          <EmptyState
            icon={<History className="h-5 w-5" aria-hidden="true" />}
            title={t("mailImport.history.empty")}
            description={t("mailImport.history.emptyDescription")}
            action={
              embedded ? undefined : (
                <Link href="/tools/mail-import" className="inline-flex">
                  <Button variant="primary">{t("mailImport.history.backToQueue")}</Button>
                </Link>
              )
            }
          />
        ) : (
          <Surface padding="md" className="space-y-4">
            {/* Desktop Table */}
            <div className="hidden overflow-x-auto md:block">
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
                      <td className="py-3 font-mono text-[13px] text-[var(--color-text-strong)]">
                        {item.id}
                      </td>
                      <td className="py-3 text-[13px]">{t(`mailImport.ranges.${item.range}`)}</td>
                      <td className="py-3">
                        <Badge tone={getRunStatusTone(item.status)}>
                          {t(`mailImport.run.status.${item.status}`)}
                        </Badge>
                      </td>
                      <td className="py-3 text-[13px] tabular-nums font-mono">{item.attemptCount}</td>
                      <td className="py-3 text-[var(--color-text-muted)] text-[13px]">
                        {formatDateTime(item.createdAt, locale)}
                      </td>
                      <td className="py-3 text-[var(--color-text-muted)] text-[13px]">
                        {formatDateTime(item.updatedAt, locale)}
                      </td>
                      <td className="py-3 text-right">
                        <Button
                          size="sm"
                          variant="secondary"
                          onClick={() => setSelectedRun(item)}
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

            {/* Mobile Cards */}
            <div className="grid gap-3 md:hidden">
              {items.map((item) => (
                <Surface
                  key={item.id}
                  padding="md"
                  className="border border-[var(--color-border-subtle)] space-y-3"
                >
                  <div className="flex items-start justify-between gap-2">
                    <div>
                      <span className="text-[13px] font-semibold text-[var(--color-text-strong)] block">
                        {t(`mailImport.ranges.${item.range}`)}
                      </span>
                      <span className="font-mono text-[12px] text-[var(--color-text-muted)] block mt-0.5">
                        {item.id}
                      </span>
                    </div>
                    <Badge tone={getRunStatusTone(item.status)}>
                      {t(`mailImport.run.status.${item.status}`)}
                    </Badge>
                  </div>

                  <div className="grid grid-cols-2 gap-2 pt-2 border-t border-[var(--color-border-subtle)] text-[12px]">
                    <div>
                      <span className="text-[var(--color-text-muted)] block">
                        {t("mailImport.history.startedAt")}
                      </span>
                      <span className="text-[var(--color-text-strong)]">
                        {formatDateTime(item.createdAt, locale)}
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
                      onClick={() => setSelectedRun(item)}
                      className="h-8 px-3 text-[12px]"
                    >
                      {t("mailImport.history.viewDetail")}
                    </Button>
                  </div>
                </Surface>
              ))}
            </div>

            {/* Pagination Controls */}
            {(page > 0 || hasNextPage || items.length === size) && (
              <div className="body-sm flex items-center justify-between border-t border-[var(--color-border-subtle)] pt-3 text-[var(--color-text-muted)]">
                <span>{t("mailImport.history.pageInfo", { page: page + 1 })}</span>
                <div className="flex gap-2">
                  <Button
                    variant="secondary"
                    disabled={page === 0 || loading}
                    onClick={() => void loadHistory(page - 1)}
                  >
                    {t("mailImport.history.previous")}
                  </Button>
                  <Button
                    variant="secondary"
                    disabled={!hasNextPage || loading}
                    onClick={() => void loadHistory(page + 1)}
                  >
                    {t("mailImport.history.next")}
                  </Button>
                </div>
              </div>
            )}
          </Surface>
        )}
      </div>

      {/* Run Detail Modal */}
      <Transition show={Boolean(selectedRun)} as={Fragment}>
        <Dialog onClose={() => setSelectedRun(null)} className="relative z-50">
          <Transition.Child
            as={Fragment}
            enter="transition-opacity ease-out duration-200"
            enterFrom="opacity-0"
            enterTo="opacity-100"
            leave="transition-opacity ease-in duration-150"
            leaveFrom="opacity-100"
            leaveTo="opacity-0"
          >
            <div
              className="fixed inset-0 bg-[color-mix(in_oklab,var(--color-neutral-900)_40%,transparent)]"
              aria-hidden="true"
            />
          </Transition.Child>

          <div className="fixed inset-0 overflow-y-auto">
            <div className="flex min-h-full items-center justify-center p-4">
              <Transition.Child
                as={Fragment}
                enter="transition ease-out duration-200 transform"
                enterFrom="opacity-0 scale-95"
                enterTo="opacity-100 scale-100"
                leave="transition ease-in duration-150 transform"
                leaveFrom="opacity-100 scale-100"
                leaveTo="opacity-0 scale-95"
              >
                <Dialog.Panel className="w-full max-w-lg rounded-[18px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] shadow-xl overflow-hidden">
                  {/* Header */}
                  <div className="flex items-center justify-between border-b border-[var(--color-border-subtle)] px-6 py-4">
                    <div className="flex items-center gap-2.5">
                      <div className="flex h-9 w-9 items-center justify-center rounded-[10px] bg-[var(--color-primary-50)] text-[var(--color-primary-600)]">
                        <Mail className="h-4 w-4" aria-hidden="true" />
                      </div>
                      <Dialog.Title className="headline-sm text-[var(--color-text-strong)] text-[16px]">
                        {t("mailImport.history.detailTitle")}
                      </Dialog.Title>
                    </div>
                    <button
                      type="button"
                      onClick={() => setSelectedRun(null)}
                      className="rounded-[8px] p-1.5 text-[var(--color-text-muted)] hover:bg-[var(--color-surface-muted)] hover:text-[var(--color-text-strong)] transition-colors"
                      aria-label={t("common.close")}
                    >
                      <X className="h-4 w-4" aria-hidden="true" />
                    </button>
                  </div>

                  {/* Body Content */}
                  {selectedRun ? (
                    <div className="p-6 space-y-4">
                      <div className="grid grid-cols-2 gap-4">
                        <div>
                          <label className="text-[12px] font-medium text-[var(--color-text-muted)] block">
                            {t("mailImport.history.runId")}
                          </label>
                          <span className="font-mono text-[13px] text-[var(--color-text-strong)] block mt-0.5">
                            {selectedRun.id}
                          </span>
                        </div>
                        <div>
                          <label className="text-[12px] font-medium text-[var(--color-text-muted)] block">
                            {t("mailImport.history.range")}
                          </label>
                          <span className="text-[13px] font-semibold text-[var(--color-text-strong)] block mt-0.5">
                            {t(`mailImport.ranges.${selectedRun.range}`)}
                          </span>
                        </div>
                        <div>
                          <label className="text-[12px] font-medium text-[var(--color-text-muted)] block">
                            {t("mailImport.history.status")}
                          </label>
                          <div className="mt-1">
                            <Badge tone={getRunStatusTone(selectedRun.status)}>
                              {t(`mailImport.run.status.${selectedRun.status}`)}
                            </Badge>
                          </div>
                        </div>
                        <div>
                          <label className="text-[12px] font-medium text-[var(--color-text-muted)] block">
                            {t("mailImport.history.attempts")}
                          </label>
                          <span className="font-mono text-[13px] text-[var(--color-text-strong)] block mt-0.5">
                            {selectedRun.attemptCount}
                          </span>
                        </div>
                        <div>
                          <label className="text-[12px] font-medium text-[var(--color-text-muted)] block">
                            {t("mailImport.history.startedAt")}
                          </label>
                          <span className="text-[13px] text-[var(--color-text-strong)] block mt-0.5">
                            {formatDateTime(selectedRun.createdAt, locale)}
                          </span>
                        </div>
                        <div>
                          <label className="text-[12px] font-medium text-[var(--color-text-muted)] block">
                            {t("mailImport.history.updatedAt")}
                          </label>
                          <span className="text-[13px] text-[var(--color-text-strong)] block mt-0.5">
                            {formatDateTime(selectedRun.updatedAt, locale)}
                          </span>
                        </div>
                      </div>

                      {/* Truthful message: Summary Unavailable */}
                      <div
                        role="note"
                        className="text-[12px] text-[var(--color-text-muted)] bg-[var(--color-surface-muted)] p-3 rounded-[10px] border border-[var(--color-border-subtle)] leading-relaxed"
                      >
                        {t("mailImport.history.summaryUnavailable")}
                      </div>
                    </div>
                  ) : null}

                  {/* Footer */}
                  <div className="border-t border-[var(--color-border-subtle)] px-6 py-3.5 bg-[var(--color-surface-muted)] flex justify-end">
                    <Button type="button" variant="secondary" onClick={() => setSelectedRun(null)}>
                      {t("common.close")}
                    </Button>
                  </div>
                </Dialog.Panel>
              </Transition.Child>
            </div>
          </div>
        </Dialog>
      </Transition>
    </>
  );

  if (embedded) {
    return content;
  }

  return (
    <ProtectedShell title={t("mailImport.history.title")} hideContentHeader>
      <PageHeader
        eyebrow={t("mailImport.title")}
        title={t("mailImport.history.title")}
        description={t("mailImport.history.description")}
        actions={
          <Link href="/tools/mail-import" className="inline-flex">
            <Button variant="secondary">{t("mailImport.history.backToQueue")}</Button>
          </Link>
        }
      />
      {content}
    </ProtectedShell>
  );
}
