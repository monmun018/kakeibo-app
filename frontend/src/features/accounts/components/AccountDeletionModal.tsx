"use client";

import React, { useCallback, useRef, useState } from "react";
import { useQueryClient } from "@tanstack/react-query";
import { getAccountDeletionOperation } from "../api";
import { Dialog } from "@headlessui/react";
import {
  AlertTriangle,
  Archive,
  CheckCircle2,
  Download,
  Loader2,
  RefreshCw,
  ShieldAlert,
  Trash2,
  X,
} from "lucide-react";
import { useI18n } from "../../../components/i18n-provider";
import { useNotification } from "../../../components/notification-provider";
import { Button } from "../../../components/button";
import { MoneyText } from "../../../components/ui/money-text";
import { getCategoryIcon } from "../../../lib/category-icons";
import { cn } from "../../../lib/cn";
import { generateUuid } from "../../../lib/uuid";
import { createBackupJob, downloadBackupZip, getBackupJob } from "../../backup/api";
import { useAccountDeletionPreview, useDeleteAccountMutation } from "../queries";
import type { Account, AccountTransferPolicy, DeleteAccountInput } from "../model";

export type AccountDeletionModalProps = {
  /** The account to be deleted. */
  account: Account;
  /** Callback to close the modal. */
  onClose: () => void;
  /** Callback when user chooses to archive instead of deleting. */
  onArchive: (account: Account) => void;
  /** Callback when account is successfully deleted. */
  onDeleted: (account: Account) => void;
};

/**
 * Multi-step safe deletion modal wizard enforcing data integrity, transfer preservation,
 * pre-deletion backup acknowledgement, and explicit account name confirmation.
 */
export function AccountDeletionModal({
  account,
  onClose,
  onArchive,
  onDeleted,
}: AccountDeletionModalProps) {
  const { t } = useI18n();
  const notification = useNotification();
  const Icon = getCategoryIcon(account.icon || "wallet");

  // Step 1: Fetch deletion preview and impact calculation
  const {
    data: preview,
    isLoading: isPreviewLoading,
    isError: isPreviewError,
    isFetching: isPreviewFetching,
    refetch: refetchPreview,
  } = useAccountDeletionPreview(account.id);

  const deleteAccountMutation = useDeleteAccountMutation();
  const queryClient = useQueryClient();
  const submissionRef = useRef<DeleteAccountInput | null>(null);
  const [requestUncertain, setRequestUncertain] = useState(false);
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [backupJobId, setBackupJobId] = useState<string | null>(null);
  const [backupExpiresAt, setBackupExpiresAt] = useState<string | null>(null);
  const [backupError, setBackupError] = useState<string | null>(null);
  const mountedRef = useRef(true);
  const pollBusyRef = useRef(false);

  // Step 2: Policy & User interaction states
  const [selectedPolicy, setSelectedPolicy] = useState<AccountTransferPolicy>("PRESERVE_COUNTERPART");
  const [isBackupDownloaded, setIsBackupDownloaded] = useState(false);
  const [isDownloadingBackup, setIsDownloadingBackup] = useState(false);
  const [backupAcknowledged, setBackupAcknowledged] = useState(false);
  const [backupSkipped, setBackupSkipped] = useState(false);
  const [typedConfirmationName, setTypedConfirmationName] = useState("");
  const [submitError, setSubmitError] = useState<string | null>(null);
  const [isConflictError, setIsConflictError] = useState(false);
  const pollIntervalRef = useRef<NodeJS.Timeout | null>(null);

  // Clean up polling interval on unmount via React 19 ref callback
  const attachLifecycleRef = useCallback((node: HTMLDivElement | null) => {
    if (!node) return;
    mountedRef.current = true;
    return () => {
      mountedRef.current = false;
      if (pollIntervalRef.current) {
        clearInterval(pollIntervalRef.current);
        pollIntervalRef.current = null;
      }
    };
  }, []);

  // Update default policy once preview is loaded
  const [prevPreview, setPrevPreview] = useState(preview);
  if (preview !== prevPreview) {
    setPrevPreview(preview);
    if (preview) {
      if (preview.transfersCount > 0 && preview.eligiblePolicies.includes("PRESERVE_COUNTERPART")) {
        setSelectedPolicy("PRESERVE_COUNTERPART");
      } else if (preview.transfersCount > 0) {
        setSelectedPolicy(preview.eligiblePolicies[0] || "DELETE_RELATED");
      } else {
        setSelectedPolicy("NONE");
      }
    }
  }

  // Step 3: Pre-deletion backup export handler
  const handleDownloadBackup = async () => {
    if (isDownloadingBackup || isSubmitting || requestUncertain) return;
    setIsDownloadingBackup(true);
    setBackupError(null);
    setBackupJobId(null);
    setBackupExpiresAt(null);
    setIsBackupDownloaded(false);
    setBackupAcknowledged(false);
    try {
      const job = await createBackupJob();
      notification.info(t("accountsPage.safeDelete.downloadingBackup"));

      if (!mountedRef.current) return;
      // Poll until backup ZIP is ready
      pollIntervalRef.current = setInterval(async () => {
        if (pollBusyRef.current || !mountedRef.current) return;
        pollBusyRef.current = true;
        try {
          const updated = await getBackupJob(job.jobId);
          if (!mountedRef.current) return;
          if (updated.status === "EXPIRED" || Date.parse(updated.expiresAt) <= Date.now()) {
            throw new Error(t("accountsPage.safeDelete.backupExpired"));
          }
          if (updated.status === "COMPLETED") {
            if (pollIntervalRef.current) {
              clearInterval(pollIntervalRef.current);
              pollIntervalRef.current = null;
            }
            const blob = await downloadBackupZip(updated.jobId);
            if (!mountedRef.current) return;
            const url = window.URL.createObjectURL(blob);
            const a = document.createElement("a");
            a.href = url;
            a.download = `kakeibo-backup-pre-deletion-${account.name.replace(/\s+/g, "_")}-${new Date()
              .toISOString()
              .slice(0, 10)}.zip`;
            document.body.appendChild(a);
            a.click();
            document.body.removeChild(a);
            window.URL.revokeObjectURL(url);

            setIsDownloadingBackup(false);
            setIsBackupDownloaded(true);
            setBackupJobId(updated.jobId);
            setBackupExpiresAt(updated.expiresAt);
            setBackupAcknowledged(false);
            setBackupSkipped(false);
            notification.success(t("accountsPage.safeDelete.backupDownloaded"));
          } else if (updated.status === "FAILED") {
            if (pollIntervalRef.current) {
              clearInterval(pollIntervalRef.current);
              pollIntervalRef.current = null;
            }
            setIsDownloadingBackup(false);
            setBackupError(updated.errorMessage || t("accountsPage.errors.save"));
          }
        } catch (pollErr) {
          if (pollIntervalRef.current) clearInterval(pollIntervalRef.current);
          pollIntervalRef.current = null;
          if (mountedRef.current) {
            setIsDownloadingBackup(false);
            setBackupError(pollErr instanceof Error ? pollErr.message : t("accountsPage.errors.save"));
          }
        } finally {
          pollBusyRef.current = false;
        }
      }, 1500);
    } catch (err: unknown) {
      setIsDownloadingBackup(false);
      const msg = err instanceof Error ? err.message : t("accountsPage.errors.save");
      setBackupError(msg);
    }
  };

  // Preserve the complete request across ambiguous retries; the receipt may already exist.
  const isNameMatched = typedConfirmationName.trim() === (preview?.accountName ?? account.name).trim();
  const backupAvailable = isBackupDownloaded && Boolean(backupJobId) && Boolean(backupExpiresAt)
    && Date.parse(backupExpiresAt!) > Date.now();
  const isBackupSatisfied = backupSkipped || (backupAcknowledged && backupAvailable);
  const canSubmit = !isSubmitting && (requestUncertain || (isNameMatched && isBackupSatisfied
    && !isDownloadingBackup && !isPreviewFetching && !isPreviewError && !isConflictError
    && Boolean(preview) && preview!.blockers.length === 0));

  const finishDeletion = () => {
    queryClient.invalidateQueries();
    notification.success(t("accountsPage.status.deleted"));
    onDeleted(account);
    onClose();
  };

  const recoverDeletion = async (operationId: string) => {
    try {
      const operation = await getAccountDeletionOperation(operationId);
      return operation.operationId === operationId && operation.accountId === account.id && Boolean(operation.completedAt);
    } catch {
      return false;
    }
  };

  const handleDelete = async () => {
    if (!canSubmit || !preview || isSubmitting) return;
    setIsSubmitting(true);
    setSubmitError(null);
    try {
      if (!submissionRef.current) {
        const operationId = generateUuid();
        submissionRef.current = {
          operationId,
          idempotencyKey: operationId,
          previewRevision: preview.previewRevision,
          transferPolicy: selectedPolicy,
          confirmationAccountName: typedConfirmationName.trim(),
          backupJobId: backupSkipped ? null : backupJobId,
          backupAcknowledged,
          backupSkipped,
        };
      }
      const payload = submissionRef.current;
      if (requestUncertain && await recoverDeletion(payload.operationId!)) {
        finishDeletion();
        return;
      }
      await deleteAccountMutation.mutateAsync({ id: account.id, payload });
      finishDeletion();
    } catch (err: unknown) {
      const error = err as { status?: number; message?: string };
      const operationId = submissionRef.current?.operationId;
      if (operationId && await recoverDeletion(operationId)) {
        finishDeletion();
        return;
      }
      const definitiveRejection = error.status !== undefined && error.status >= 400
        && error.status < 500 && error.status !== 408;
      setRequestUncertain(!definitiveRejection);
      if (definitiveRejection) submissionRef.current = null;
      if (error.status === 409) {
        setIsConflictError(true);
        setBackupAcknowledged(false);
        setSubmitError(t("accountsPage.safeDelete.errorConflict"));
      } else {
        setSubmitError(error.message || t("accountsPage.errors.delete"));
      }
    } finally {
      setIsSubmitting(false);
    }
  };

  const hasHistory = Boolean(
    preview &&
      (preview.activeTransactionsCount > 0 ||
        preview.transfersCount > 0 ||
        preview.softDeletedTransactionsCount > 0),
  );

  return (
    <Dialog open onClose={() => { if (!isSubmitting && !requestUncertain) onClose(); }} className="relative z-50">
      <div
        ref={attachLifecycleRef}
        className="fixed inset-0 bg-[color-mix(in_oklab,var(--color-neutral-900)_50%,transparent)] transition-opacity"
        aria-hidden="true"
      />
      <div className="fixed inset-0 flex items-center justify-center p-4">
        <Dialog.Panel className="w-full max-w-2xl max-h-[90vh] flex flex-col rounded-[20px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] shadow-2xl overflow-hidden">
          {/* Modal Header */}
          <div className="flex items-center justify-between border-b border-[var(--color-border-subtle)] px-6 py-4">
            <div className="flex items-center gap-3">
              <div
                className="flex h-10 w-10 items-center justify-center rounded-[12px] text-white shadow-xs"
                style={{ backgroundColor: account.color || "#0284c7" }}
              >
                <Icon className="h-5 w-5" />
              </div>
              <div>
                <Dialog.Title className="text-lg font-bold text-[var(--color-text-strong)]">
                  {t("accountsPage.safeDelete.title")}
                </Dialog.Title>
                <p className="text-xs text-[var(--color-text-muted)]">{account.name}</p>
              </div>
            </div>
            <button
              type="button"
              onClick={onClose}
              disabled={isSubmitting || requestUncertain}
              className="rounded-[10px] p-2 text-[var(--color-text-muted)] hover:bg-[var(--color-surface-muted)] hover:text-[var(--color-text-strong)] transition"
              aria-label="Close"
            >
              <X className="h-5 w-5" />
            </button>
          </div>

          {/* Modal Content */}
          <div className="flex-1 overflow-y-auto px-6 py-5 space-y-6">
            {isPreviewLoading ? (
              <div className="py-12 flex flex-col items-center justify-center gap-3 text-[var(--color-text-muted)]">
                <Loader2 className="h-8 w-8 animate-spin text-[var(--color-primary-700)]" />
                <p className="text-sm font-medium">{t("accountsPage.safeDelete.previewLoading")}</p>
              </div>
            ) : isPreviewError || !preview ? (
              <div className="py-8 flex flex-col items-center justify-center gap-3 text-center">
                <AlertTriangle className="h-10 w-10 text-[var(--color-error-600)]" />
                <p className="text-sm text-[var(--color-text-strong)] font-medium">
                  {t("accountsPage.safeDelete.previewError")}
                </p>
                <Button variant="secondary" size="sm" onClick={() => refetchPreview()}>
                  <RefreshCw className="h-4 w-4 mr-1.5" />
                  {t("accountsPage.safeDelete.refreshPreview")}
                </Button>
              </div>
            ) : (
              <>
                {/* 1. Advisory Banner: Recommend Archiving */}
                {hasHistory ? (
                  <div className="rounded-[14px] border border-amber-300 bg-amber-50/70 p-4">
                    <div className="flex items-start gap-3">
                      <ShieldAlert className="h-5 w-5 shrink-0 text-amber-600 mt-0.5" />
                      <div className="flex-1 space-y-2">
                        <h4 className="text-sm font-bold text-amber-900">
                          {t("accountsPage.safeDelete.advisoryTitle")}
                        </h4>
                        <p className="text-xs text-amber-800 leading-relaxed">
                          {t("accountsPage.safeDelete.advisoryDesc")}
                        </p>
                        <div className="pt-1">
                          <Button
                            type="button"
                            variant="secondary"
                            size="sm"
                            leftIcon={<Archive className="h-4 w-4" />}
                            onClick={() => {
                              onClose();
                              onArchive(account);
                            }}
                          >
                            {t("accountsPage.safeDelete.archiveInstead")}
                          </Button>
                        </div>
                      </div>
                    </div>
                  </div>
                ) : null}

                {/* 2. Transfer Policy Selection (if transfers exist) */}
                {preview.transfersCount > 0 ? (
                  <div className="space-y-3">
                    <h4 className="text-sm font-bold text-[var(--color-text-strong)]">
                      {t("accountsPage.safeDelete.policyTitle")} ({preview.transfersCount} giao dịch chuyển tiền)
                    </h4>
                    <div className="grid grid-cols-1 gap-2.5 sm:grid-cols-2">
                      {/* Option 1: PRESERVE_COUNTERPART */}
                      <label
                        className={cn(
                          "relative flex flex-col justify-between rounded-[14px] border p-4 cursor-pointer transition",
                          selectedPolicy === "PRESERVE_COUNTERPART"
                            ? "border-[var(--color-primary-700)] bg-[var(--color-primary-50)]/50 ring-1 ring-[var(--color-primary-700)]"
                            : "border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] hover:border-[var(--color-border-strong)]",
                        )}
                      >
                        <div className="flex items-start justify-between gap-2">
                          <div className="space-y-1">
                            <span className="text-sm font-bold text-[var(--color-text-strong)] block">
                              {t("accountsPage.safeDelete.policyPreserveTitle")}
                            </span>
                            <p className="text-xs text-[var(--color-text-muted)] leading-relaxed">
                              {t("accountsPage.safeDelete.policyPreserveDesc")}
                            </p>
                          </div>
                          <input
                            type="radio"
                        disabled={isSubmitting || requestUncertain}
                            name="transferPolicy"
                            value="PRESERVE_COUNTERPART"
                            checked={selectedPolicy === "PRESERVE_COUNTERPART"}
                            onChange={() => setSelectedPolicy("PRESERVE_COUNTERPART")}
                            className="h-4 w-4 mt-1 text-[var(--color-primary-700)] focus:ring-[var(--focus-ring)]"
                          />
                        </div>
                      </label>

                      {/* Option 2: DELETE_RELATED */}
                      <label
                        className={cn(
                          "relative flex flex-col justify-between rounded-[14px] border p-4 cursor-pointer transition",
                          selectedPolicy === "DELETE_RELATED"
                            ? "border-[var(--color-error-600)] bg-[var(--color-error-50)]/50 ring-1 ring-[var(--color-error-600)]"
                            : "border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] hover:border-[var(--color-border-strong)]",
                        )}
                      >
                        <div className="flex items-start justify-between gap-2">
                          <div className="space-y-1">
                            <span className="text-sm font-bold text-[var(--color-text-strong)] block">
                              {t("accountsPage.safeDelete.policyDeleteRelatedTitle")}
                            </span>
                            <p className="text-xs text-[var(--color-text-muted)] leading-relaxed">
                              {t("accountsPage.safeDelete.policyDeleteRelatedDesc")}
                            </p>
                          </div>
                          <input
                            type="radio"
                        disabled={isSubmitting || requestUncertain}
                            name="transferPolicy"
                            value="DELETE_RELATED"
                            checked={selectedPolicy === "DELETE_RELATED"}
                            onChange={() => setSelectedPolicy("DELETE_RELATED")}
                            className="h-4 w-4 mt-1 text-[var(--color-error-600)] focus:ring-[var(--focus-ring)]"
                          />
                        </div>
                      </label>
                    </div>
                  </div>
                ) : null}

                {/* 3. Affected Wallets Simulation */}
                {preview.affectedWallets && preview.affectedWallets.length > 0 ? (
                  <div className="space-y-2.5">
                    <div className="flex items-center justify-between">
                      <h4 className="text-sm font-bold text-[var(--color-text-strong)]">
                        {t("accountsPage.safeDelete.affectedWalletsTitle")}
                      </h4>
                      <span className="text-xs text-[var(--color-text-muted)]">
                        {preview.affectedWallets.length} ví liên quan
                      </span>
                    </div>
                    <div className="overflow-hidden rounded-[14px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] text-xs">
                      <div className="grid grid-cols-12 bg-[var(--color-surface-muted)] px-3.5 py-2 font-semibold text-[var(--color-text-muted)] border-b border-[var(--color-border-subtle)]">
                        <span className="col-span-5">Ví đối ứng</span>
                        <span className="col-span-3 text-right">{t("accountsPage.safeDelete.currentBalance")}</span>
                        <span className="col-span-4 text-right">{t("accountsPage.safeDelete.simulatedBalance")}</span>
                      </div>
                      <div className="divide-y divide-[var(--color-border-subtle)]">
                        {preview.affectedWallets.map((wallet) => {
                          const simulatedBalance =
                            selectedPolicy === "PRESERVE_COUNTERPART"
                              ? wallet.preserveCounterpartSimulatedBalance
                              : wallet.deleteRelatedSimulatedBalance;
                          const isChanged = simulatedBalance !== wallet.currentBalance;

                          return (
                            <div
                              key={wallet.counterpartAccountId}
                              className="grid grid-cols-12 items-center px-3.5 py-2.5 hover:bg-[var(--color-surface-muted)]/40 transition"
                            >
                              <div className="col-span-5 flex flex-col pr-2">
                                <span className="font-semibold text-[var(--color-text-strong)] truncate">
                                  {wallet.counterpartAccountName}
                                  {wallet.isArchived ? (
                                    <span className="ml-1.5 rounded-sm bg-neutral-200 px-1 py-0.2 text-[10px] text-neutral-700">
                                      {t("accountsPage.statusTabs.archived")}
                                    </span>
                                  ) : null}
                                </span>
                                <span className="text-[10px] text-[var(--color-text-muted)]">
                                  {wallet.incomingTransfersCount} nhận · {wallet.outgoingTransfersCount} gửi
                                </span>
                              </div>
                              <div className="col-span-3 text-right font-medium text-[var(--color-text-muted)]">
                                <MoneyText value={wallet.currentBalance} currency={wallet.currency} />
                              </div>
                              <div className="col-span-4 text-right font-bold">
                                <span className={isChanged ? "text-[var(--color-error-600)]" : "text-[var(--color-success-700)]"}>
                                  <MoneyText value={simulatedBalance} currency={wallet.currency} />
                                </span>
                                <div className="text-[10px] font-normal text-[var(--color-text-muted)]">
                                  {isChanged
                                    ? t("accountsPage.safeDelete.balanceChange")
                                    : t("accountsPage.safeDelete.noBalanceChange")}
                                </div>
                              </div>
                            </div>
                          );
                        })}
                      </div>
                    </div>
                  </div>
                ) : null}

                {/* 4. Direct Data Loss Summary */}
                <div className="space-y-2.5">
                  <h4 className="text-sm font-bold text-[var(--color-text-strong)]">
                    {t("accountsPage.safeDelete.impactSummaryTitle")}
                  </h4>
                  <div className="grid grid-cols-2 gap-2 text-xs">
                    <div className="rounded-[12px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)]/40 p-3">
                      <span className="text-[var(--color-text-muted)] block">
                        {t("accountsPage.safeDelete.directTransactions")}
                      </span>
                      <span className="text-base font-extrabold text-[var(--color-text-strong)]">
                        {preview.directTransactionsCount}
                      </span>
                    </div>
                    <div className="rounded-[12px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)]/40 p-3">
                      <span className="text-[var(--color-text-muted)] block">
                        {t("accountsPage.safeDelete.softDeletedTransactions")}
                      </span>
                      <span className="text-base font-extrabold text-[var(--color-text-strong)]">
                        {preview.softDeletedTransactionsCount}
                      </span>
                    </div>
                    <div className="rounded-[12px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)]/40 p-3">
                      <span className="text-[var(--color-text-muted)] block">
                        {t("accountsPage.safeDelete.importRules")}
                      </span>
                      <span className="text-base font-extrabold text-[var(--color-text-strong)]">
                        {preview.bankImportRulesCount}
                      </span>
                    </div>
                    <div className="rounded-[12px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)]/40 p-3">
                      <span className="text-[var(--color-text-muted)] block">
                        {t("accountsPage.safeDelete.csvSessions")}
                      </span>
                      <span className="text-base font-extrabold text-[var(--color-text-strong)]">
                        {preview.csvImportSessionsCount}
                      </span>
                    </div>
                  </div>
                </div>

                {/* 5. Pre-deletion Backup Step */}
                <div className="rounded-[14px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)]/30 p-4 space-y-3">
                  <div className="flex items-start justify-between gap-2">
                    <div>
                      <h4 className="text-sm font-bold text-[var(--color-text-strong)] flex items-center gap-1.5">
                        <Download className="h-4 w-4 text-[var(--color-primary-700)]" />
                        {t("accountsPage.safeDelete.backupTitle")}
                      </h4>
                      <p className="text-xs text-[var(--color-text-muted)] mt-1">
                        {t("accountsPage.safeDelete.backupDesc")}
                      </p>
                    </div>
                    <Button
                      type="button"
                      variant="secondary"
                      size="sm"
                      loading={isDownloadingBackup}
                      leftIcon={<Download className="h-4 w-4" />}
                      disabled={isSubmitting || requestUncertain}
                      onClick={handleDownloadBackup}
                    >
                      {t("accountsPage.safeDelete.downloadBackup")}
                    </Button>
                  </div>

                  {backupError ? <p role="alert" className="text-xs text-[var(--color-error-700)]">{backupError}</p> : null}
                  {/* Acknowledgement Options */}
                  <div className="pt-2 border-t border-[var(--color-border-subtle)] space-y-2">
                    <label className="flex items-center gap-2 cursor-pointer text-xs text-[var(--color-text-strong)]">
                      <input
                        type="checkbox"
                        disabled={!backupAvailable || isSubmitting || requestUncertain}
                        checked={backupAcknowledged}
                        onChange={(e) => {
                          setBackupAcknowledged(e.target.checked);
                          if (e.target.checked) setBackupSkipped(false);
                        }}
                        className="h-4 w-4 rounded text-[var(--color-primary-700)] focus:ring-[var(--focus-ring)]"
                      />
                      <span>{t("accountsPage.safeDelete.backupAcknowledged")}</span>
                    </label>

                    <label className="flex items-center gap-2 cursor-pointer text-xs text-[var(--color-text-muted)]">
                      <input
                        type="checkbox"
                        disabled={isSubmitting || requestUncertain}
                        checked={backupSkipped}
                        onChange={(e) => {
                          setBackupSkipped(e.target.checked);
                          if (e.target.checked) setBackupAcknowledged(false);
                        }}
                        className="h-4 w-4 rounded text-[var(--color-error-600)] focus:ring-[var(--focus-ring)]"
                      />
                      <span>{t("accountsPage.safeDelete.backupSkipped")}</span>
                    </label>
                  </div>
                </div>

                {/* 6. Name Confirmation Input */}
                <div className="space-y-2">
                  <label className="block text-xs font-semibold text-[var(--color-text-strong)]">
                    {t("accountsPage.safeDelete.confirmTypePrompt", { name: account.name })}
                  </label>
                  <div className="relative">
                    <input
                      type="text"
                      disabled={isSubmitting || requestUncertain}
                      value={typedConfirmationName}
                      onChange={(e) => setTypedConfirmationName(e.target.value)}
                      placeholder={t("accountsPage.safeDelete.confirmTypePlaceholder")}
                      className="w-full rounded-[12px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3.5 py-2.5 text-sm text-[var(--color-text-strong)] placeholder:text-[var(--color-text-muted)] focus:border-[var(--color-primary-700)] focus:outline-none focus:ring-2 focus:ring-[var(--focus-ring)]"
                    />
                    {isNameMatched ? (
                      <CheckCircle2 className="absolute right-3 top-3 h-4 w-4 text-[var(--color-success-600)]" />
                    ) : null}
                  </div>
                </div>

                {/* 7. Inline Submit Error / Conflict Alert */}
                {submitError ? (
                  <div className="rounded-[12px] border border-[var(--color-error-300)] bg-[var(--color-error-50)] p-3 text-xs text-[var(--color-error-800)] flex items-start justify-between gap-2">
                    <p className="flex-1">{submitError}</p>
                    {isConflictError ? (
                      <Button
                        type="button"
                        variant="secondary"
                        size="sm"
                        onClick={() => {
                          setSubmitError(null);
                          setIsConflictError(false);
                          submissionRef.current = null;
                          setBackupAcknowledged(false);
                          refetchPreview();
                        }}
                      >
                        <RefreshCw className="h-3.5 w-3.5 mr-1" />
                        {t("accountsPage.safeDelete.refreshPreview")}
                      </Button>
                    ) : null}
                  </div>
                ) : null}
              </>
            )}
          </div>

          {/* Modal Footer */}
          <div className="flex items-center justify-end gap-2.5 border-t border-[var(--color-border-subtle)] px-6 py-4 bg-[var(--color-surface-muted)]/20">
            <Button
              type="button"
              variant="secondary"
              disabled={isSubmitting || requestUncertain}
              onClick={onClose}
            >
              {t("common.cancel") || "Hủy"}
            </Button>
            <Button
              type="button"
              variant="danger"
              disabled={!canSubmit}
              loading={isSubmitting}
              leftIcon={<Trash2 className="h-4 w-4" />}
              onClick={handleDelete}
            >
              {isSubmitting
                ? t("accountsPage.safeDelete.deleting")
                : t("accountsPage.safeDelete.deleteButton")}
            </Button>
          </div>
        </Dialog.Panel>
      </div>
    </Dialog>
  );
}
