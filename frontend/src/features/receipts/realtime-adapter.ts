import type { QueryClient } from "@tanstack/react-query";
import type {
  RealtimeAdapterContext,
  RealtimeFeatureAdapter,
  RealtimeSignalEnvelope,
} from "../realtime";

const RECEIPT_EVENT_TYPES = [
  "receipt.processing",
  "receipt.review-ready",
  "receipt.posted",
  "receipt.failed",
  "receipt.cancelled",
  "draft.updated",
  "stream.reset",
] as const;

function resolveReceiptId(signal: RealtimeSignalEnvelope): string | null {
  if (typeof signal.receiptId === "string" && signal.receiptId.length > 0) {
    return signal.receiptId;
  }
  if (typeof signal.resourceId === "string" && signal.resourceId.length > 0) {
    return signal.resourceId;
  }
  const payloadReceiptId = signal.payload?.receiptId;
  return typeof payloadReceiptId === "string" && payloadReceiptId.length > 0
    ? payloadReceiptId
    : null;
}

function patchReceiptListStatus(
  queryClient: QueryClient | null,
  receiptId: string | null,
  nextStatus: string,
): void {
  if (!queryClient || !receiptId) {
    return;
  }

  const updateList = (old: unknown) => {
    if (!Array.isArray(old)) return old;
    return old.map((item: Record<string, unknown>) =>
      item.id === receiptId || item.receiptId === receiptId
        ? { ...item, status: nextStatus, receiptStatus: nextStatus }
        : item,
    );
  };

  queryClient.setQueryData(["receipts", "list"], updateList);
  queryClient.setQueriesData({ queryKey: ["receipts"] }, updateList);
}

/**
 * Applies receipt-specific cache patches, targeted detail invalidations, and non-replayed user
 * toasts from a normalized {@link RealtimeSignalEnvelope}.
 */
export function handleReceiptSignal(
  signal: RealtimeSignalEnvelope,
  context: RealtimeAdapterContext,
): void {
  const { queryClient, notify } = context;
  const receiptId = resolveReceiptId(signal);
  const isReplayed = signal.payload?.replayed === true;

  if (signal.type === "stream.reset") {
    queryClient?.invalidateQueries({ queryKey: ["receipts"] });
    return;
  }

  if (signal.type === "receipt.review-ready") {
    patchReceiptListStatus(queryClient, receiptId, "REVIEW_READY");
    if (receiptId) {
      queryClient?.invalidateQueries({ queryKey: ["receipt", receiptId] });
      queryClient?.invalidateQueries({ queryKey: ["receipts", receiptId] });
    }
    if (!isReplayed) {
      notify?.("Hóa đơn đã sẵn sàng để kiểm tra", "success");
    }
    return;
  }

  if (signal.type === "receipt.posted") {
    patchReceiptListStatus(queryClient, receiptId, "POSTED");
    if (receiptId) {
      queryClient?.invalidateQueries({ queryKey: ["receipt", receiptId] });
    }
    if (!isReplayed) {
      notify?.("Hóa đơn đã được ghi sổ thành công", "info");
    }
    return;
  }

  if (signal.type === "receipt.failed") {
    patchReceiptListStatus(queryClient, receiptId, "FAILED");
    if (receiptId) {
      queryClient?.invalidateQueries({ queryKey: ["receipt", receiptId] });
    }
    if (!isReplayed) {
      const reason =
        signal.payload?.reason || signal.payload?.errorMessage || signal.payload?.error;
      const msg = reason ? `Xử lý hóa đơn thất bại: ${String(reason)}` : "Xử lý hóa đơn thất bại";
      notify?.(msg, "error");
    }
    return;
  }

  if (signal.type === "receipt.cancelled") {
    patchReceiptListStatus(queryClient, receiptId, "CANCELLED");
    if (receiptId) {
      queryClient?.invalidateQueries({ queryKey: ["receipt", receiptId] });
    }
    if (!isReplayed) {
      notify?.("Hóa đơn đã bị hủy", "info");
    }
    return;
  }

  if (signal.type === "draft.updated" && receiptId) {
    queryClient?.invalidateQueries({ queryKey: ["receipt", receiptId] });
    queryClient?.invalidateQueries({ queryKey: ["receipts", receiptId] });
  }
}

/**
 * Receipts realtime plugin (Option 2 Thin Signal + UI/Cache Reaction) plugged into the shared
 * {@code RealtimeProvider}.
 */
export const receiptsRealtimeAdapter: RealtimeFeatureAdapter = {
  id: "receipts",
  eventTypes: RECEIPT_EVENT_TYPES,
  supportedSchemaVersions: [1],
  getRecoveryQueryKeys: () => [["receipts"]],
  onSignal: handleReceiptSignal,
};
