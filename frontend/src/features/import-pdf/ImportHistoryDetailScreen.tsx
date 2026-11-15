"use client";

import { useQuery } from "@tanstack/react-query";
import { FileStack } from "lucide-react";
import Link from "next/link";
import { useParams } from "next/navigation";
import { Breadcrumb } from "../../components/breadcrumb";
import { Button } from "../../components/button";
import { useI18n } from "../../components/i18n-provider";
import { ProtectedShell } from "../../components/protected-shell";
import { ErrorState, LoadingState } from "../../components/ui/empty-state";
import { Surface } from "../../components/ui/surface";
import { usePageHeader } from "../../hooks/use-page-header";
import { extractErrorMessage } from "../../lib/api-error";
import { useSafeQueryClient } from "../../lib/query-client";
import { importPdfBreadcrumb } from "../../lib/route-context";
import { getImportHistoryDetail } from "./api";
import type { ImportHistoryDetailResponse } from "./model";

export function ImportHistoryDetailScreen() {
  const { t, lang } = useI18n();
  const queryClient = useSafeQueryClient();
  usePageHeader({ title: t("pdfImport.detailTitle") }, [t]);
  const params = useParams<{ fileId: string }>();
  const fileId = typeof params?.fileId === "string" ? params.fileId : "";

  const {
    data: detail = null,
    isLoading: loading,
    error: queryError,
  } = useQuery<ImportHistoryDetailResponse>(
    {
      queryKey: ["import-pdf", "history-detail", fileId],
      queryFn: () => getImportHistoryDetail(fileId),
      enabled: Boolean(fileId),
      staleTime: 0,
    },
    queryClient,
  );

  const error = queryError ? extractErrorMessage(queryError, t) || t("pdfImport.detailError") : null;

  return (
    <ProtectedShell title={t("pdfImport.detailTitle")} showRouteBreadcrumb={false}>
      <Breadcrumb
        items={importPdfBreadcrumb("detail", {
          tools: t("navGroups.tools"),
          tool: t("nav.importStatement"),
          overview: t("navGroups.overview"),
          start: t("toolsPage.startImport"),
          history: t("toolsPage.importHistory"),
          detail: t("shell.detail"),
        })}
      />
      <div className="mb-4 flex flex-wrap gap-2">
        <Link href="/tools/import-pdf/start" className="inline-flex">
          <Button variant="primary">{t("pdfImport.startNew")}</Button>
        </Link>
        <Link href="/tools/import-pdf/history" className="inline-flex">
          <Button variant="secondary">{t("pdfImport.backHistory")}</Button>
        </Link>
      </div>

      {loading ? <LoadingState label={t("pdfImport.detailLoading")} /> : null}
      {error ? (
        <ErrorState
          title={t("pdfImport.detailError")}
          description={error}
          action={
            <Link href="/tools/import-pdf/history" className="inline-flex">
              <Button variant="secondary">{t("pdfImport.backHistory")}</Button>
            </Link>
          }
        />
      ) : null}

      {detail && !loading && !error && (
        <div className="space-y-4">
          <Surface padding="lg">
            <div className="flex flex-wrap items-start justify-between gap-4">
              <div>
                <p className="eyebrow-label">{t("pdfImport.sessionTitle")}</p>
                <h2 className="headline-md mt-2 text-[var(--color-text-strong)]">
                  {t("pdfImport.sessionMetadata")}
                </h2>
                <p className="body-md mt-2 text-[var(--color-text-muted)]">
                  {t("pdfImport.sessionDescription")}
                </p>
              </div>
              <div className="inline-flex h-12 w-12 items-center justify-center rounded-[16px] border border-[var(--color-border-default)] bg-[var(--color-surface-muted)] text-[var(--color-primary-800)]">
                <FileStack className="h-5 w-5" aria-hidden="true" />
              </div>
            </div>

            <dl className="mt-5 grid gap-4 text-sm md:grid-cols-2">
              <div>
                <dt className="eyebrow-label">{t("pdfImport.sessionId")}</dt>
                <dd className="mt-1 font-mono text-xs text-[var(--color-text-strong)]">{detail.id}</dd>
              </div>
              <div>
                <dt className="eyebrow-label">{t("pdfImport.parserVersion")}</dt>
                <dd className="mt-1 title-sm text-[var(--color-text-strong)]">{detail.parserVersion}</dd>
              </div>
              <div>
                <dt className="eyebrow-label">{t("pdfImport.detailProfile")}</dt>
                <dd className="mt-1 body-md text-[var(--color-text-base)]">{detail.profile || "—"}</dd>
              </div>
              <div>
                <dt className="eyebrow-label">{t("pdfImport.accountId")}</dt>
                <dd className="mt-1 font-mono text-xs text-[var(--color-text-strong)]">
                  {detail.accountId || "—"}
                </dd>
              </div>
              <div>
                <dt className="eyebrow-label">{t("pdfImport.createdAt")}</dt>
                <dd className="mt-1 body-md text-[var(--color-text-base)]">
                  {new Date(detail.createdAt).toLocaleString(lang)}
                </dd>
              </div>
              <div>
                <dt className="eyebrow-label">{t("pdfImport.expiresAt")}</dt>
                <dd className="mt-1 body-md text-[var(--color-text-base)]">
                  {new Date(detail.expiresAt).toLocaleString(lang)}
                </dd>
              </div>
            </dl>
          </Surface>

          <Surface padding="lg">
            <div className="flex flex-col gap-2 md:flex-row md:items-end md:justify-between">
              <div>
                <p className="eyebrow-label">{t("pdfImport.payload")}</p>
                <h2 className="headline-md mt-2 text-[var(--color-text-strong)]">
                  {t("pdfImport.previewPayload")}
                </h2>
                <p className="body-md mt-2 text-[var(--color-text-muted)]">
                  {t("pdfImport.payloadDescription")}
                </p>
              </div>
              <Button
                type="button"
                variant="secondary"
                onClick={() => {
                  if (typeof navigator !== "undefined" && navigator.clipboard) {
                    void navigator.clipboard.writeText(JSON.stringify(detail.preview ?? null, null, 2));
                  }
                }}
              >
                {t("pdfImport.copyJson")}
              </Button>
            </div>
            <pre className="mt-4 overflow-x-auto rounded-[16px] border border-[var(--color-border-default)] bg-[var(--color-neutral-950)] p-4 text-xs text-slate-100">
              {JSON.stringify(detail.preview, null, 2)}
            </pre>
          </Surface>
        </div>
      )}
    </ProtectedShell>
  );
}
