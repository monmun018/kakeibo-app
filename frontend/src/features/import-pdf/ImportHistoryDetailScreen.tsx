"use client";

import { useQuery } from "@tanstack/react-query";
import { FileStack } from "lucide-react";
import Link from "next/link";
import { useParams } from "next/navigation";
import { useState } from "react";
import { Breadcrumb } from "../../components/breadcrumb";
import { Button } from "../../components/button";
import { useI18n } from "../../components/i18n-provider";
import { ProtectedShell } from "../../components/protected-shell";
import { TransactionsSecondaryNav } from "../../components/transactions-secondary-nav";
import { ErrorState, LoadingState } from "../../components/ui/empty-state";
import { PageHeader } from "../../components/ui/page-header";
import { Surface } from "../../components/ui/surface";
import { extractErrorMessage } from "../../lib/api-error";
import { useSafeQueryClient } from "../../lib/query-client";
import { importPdfBreadcrumb } from "../../lib/route-context";
import { getImportHistoryDetail } from "./api";
import type { ImportHistoryDetailResponse } from "./model";

export function ImportHistoryDetailScreen() {
  const { t } = useI18n();
  const queryClient = useSafeQueryClient();
  const params = useParams<{ fileId: string }>();
  const fileId = typeof params?.fileId === "string" ? params.fileId : "";
  const [detail, setDetail] = useState<ImportHistoryDetailResponse | null>(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useQuery(
    {
      queryKey: ["import-pdf", "history-detail", fileId],
      queryFn: async () => {
        setLoading(true);
        setError(null);
        try {
          const response = await getImportHistoryDetail(fileId);
          setDetail(response);
          return response;
        } catch (err: unknown) {
          setError(extractErrorMessage(err, t) || "Failed to load history detail.");
          return null;
        } finally {
          setLoading(false);
        }
      },
      enabled: Boolean(fileId),
      staleTime: 0,
    },
    queryClient,
  );

  return (
    <ProtectedShell
      title="Import Detail"
      showRouteBreadcrumb={false}
      hideContentHeader
      actions={
        <Link href="/tools/import-pdf/history" className="inline-flex">
          <Button variant="secondary">Back to history</Button>
        </Link>
      }
    >
      <PageHeader
        eyebrow="Tools"
        title="Import detail"
        description="Inspect a specific import session: metadata, parser version, expiry window, and the stored preview payload."
        actions={
          <Link href="/tools/import-pdf/start" className="inline-flex">
            <Button variant="primary">Start new import</Button>
          </Link>
        }
      />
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
      <TransactionsSecondaryNav />

      {loading ? <LoadingState label="Loading import detail…" /> : null}
      {error ? (
        <ErrorState
          title="Could not load import detail"
          description={error}
          action={
            <Link href="/tools/import-pdf/history" className="inline-flex">
              <Button variant="secondary">Back to history</Button>
            </Link>
          }
        />
      ) : null}

      {detail && !loading && !error && (
        <div className="space-y-4">
          <Surface padding="lg">
            <div className="flex flex-wrap items-start justify-between gap-4">
              <div>
                <p className="eyebrow-label">Import session</p>
                <h2 className="headline-md mt-2 text-[var(--color-text-strong)]">Session metadata</h2>
                <p className="body-md mt-2 text-[var(--color-text-muted)]">
                  Session IDs and account IDs are shown as-is so you can reconcile with server logs when
                  needed.
                </p>
              </div>
              <div className="inline-flex h-12 w-12 items-center justify-center rounded-[16px] border border-[var(--color-border-default)] bg-[var(--color-surface-muted)] text-[var(--color-primary-800)]">
                <FileStack className="h-5 w-5" aria-hidden="true" />
              </div>
            </div>

            <dl className="mt-5 grid gap-4 text-sm md:grid-cols-2">
              <div>
                <dt className="eyebrow-label">Session ID</dt>
                <dd className="mt-1 font-mono text-xs text-[var(--color-text-strong)]">{detail.id}</dd>
              </div>
              <div>
                <dt className="eyebrow-label">Parser Version</dt>
                <dd className="mt-1 title-sm text-[var(--color-text-strong)]">{detail.parserVersion}</dd>
              </div>
              <div>
                <dt className="eyebrow-label">Profile</dt>
                <dd className="mt-1 body-md text-[var(--color-text-base)]">{detail.profile || "—"}</dd>
              </div>
              <div>
                <dt className="eyebrow-label">Account ID</dt>
                <dd className="mt-1 font-mono text-xs text-[var(--color-text-strong)]">
                  {detail.accountId || "—"}
                </dd>
              </div>
              <div>
                <dt className="eyebrow-label">Created At</dt>
                <dd className="mt-1 body-md text-[var(--color-text-base)]">
                  {new Date(detail.createdAt).toLocaleString()}
                </dd>
              </div>
              <div>
                <dt className="eyebrow-label">Expires At</dt>
                <dd className="mt-1 body-md text-[var(--color-text-base)]">
                  {new Date(detail.expiresAt).toLocaleString()}
                </dd>
              </div>
            </dl>
          </Surface>

          <Surface padding="lg">
            <div className="flex flex-col gap-2 md:flex-row md:items-end md:justify-between">
              <div>
                <p className="eyebrow-label">Payload</p>
                <h2 className="headline-md mt-2 text-[var(--color-text-strong)]">Preview payload</h2>
                <p className="body-md mt-2 text-[var(--color-text-muted)]">
                  This is the raw preview snapshot returned by the server for this session.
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
                Copy JSON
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
