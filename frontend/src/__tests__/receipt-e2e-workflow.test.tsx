import { describe, it, expect, vi, beforeEach } from "vitest";
import { renderHook, act } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import React from "react";
import {
  createUploadManifest,
  completeUpload,
  patchReceiptDraft,
  confirmReceipt,
} from "../features/receipts/api";
import { useReceiptEventStream } from "../features/receipts/hooks/useReceiptEventStream";
import { useReceiptAutosave } from "../features/receipts/hooks/useReceiptAutosave";

// Mock bffRequest used by api.ts
vi.mock("../lib/bff-request", () => ({
  bffRequest: vi.fn(),
}));

import { bffRequest } from "../lib/bff-request";

describe("Receipt End-to-End Workflow & Concurrency", () => {
  let queryClient: QueryClient;

  beforeEach(() => {
    queryClient = new QueryClient();
    vi.clearAllMocks();
  });

  it("executes complete lifecycle: upload manifest, complete asset, SSE review-ready, autosave patch, and confirm", async () => {
    // 1. Upload manifest creation
    const mockManifestResponse = {
      receiptId: "rcpt-e2e-1",
      duplicateReceiptId: null,
      intents: [
        {
          intentId: "intent-1",
          ordinal: 1,
          url: "https://s3.local/upload/1",
          headers: {},
          expiresAt: "2026-09-08T21:00:00Z",
        },
      ],
    };
    vi.mocked(bffRequest).mockResolvedValueOnce(mockManifestResponse);

    const manifest = await createUploadManifest(
      [{ fileName: "receipt.jpg", contentType: "image/jpeg", sizeBytes: 1024, sha256: "hash1" }],
      "upload-key-1",
    );
    expect(manifest.receiptId).toBe("rcpt-e2e-1");
    expect(manifest.intents).toHaveLength(1);

    // 2. Mark asset upload complete
    vi.mocked(bffRequest).mockResolvedValueOnce({
      id: "rcpt-e2e-1",
      status: "PROCESSING",
    });
    const completed = await completeUpload("rcpt-e2e-1", "intent-1");
    expect(completed.status).toBe("PROCESSING");

    // Initialize TanStack query cache with processing receipt
    queryClient.setQueryData(["receipts", "list"], [{ id: "rcpt-e2e-1", status: "PROCESSING" }]);

    // 3. SSE event stream triggers receipt.review-ready
    const notifyMock = vi.fn();
    const { result: streamHook } = renderHook(
      () => useReceiptEventStream({ enabled: false, onNotify: notifyMock }),
      {
        wrapper: ({ children }) => <QueryClientProvider client={queryClient}>{children}</QueryClientProvider>,
      },
    );

    act(() => {
      streamHook.current.handleIncomingEvent({
        eventId: "seq-1",
        receiptId: "rcpt-e2e-1",
        aggregateVersion: 1,
        type: "receipt.review-ready",
        occurredAt: "2026-09-08T20:00:00Z",
        payload: { merchantName: "7-Eleven" },
      });
    });

    const cachedList = queryClient.getQueryData<any[]>(["receipts", "list"]);
    expect(cachedList?.[0].status).toBe("REVIEW_READY");
    expect(notifyMock).toHaveBeenCalledWith("A receipt is ready to review.", "success");

    // 4. Debounced autosave patch
    vi.useFakeTimers();
    const mockPatchSave = vi.fn().mockResolvedValue({ version: 2 });
    const { result: autosaveHook } = renderHook(() =>
      useReceiptAutosave({
        receiptId: "rcpt-e2e-1",
        initialVersion: 1,
        onSave: mockPatchSave,
      }),
    );

    act(() => {
      autosaveHook.current.scheduleSave({ merchantName: "7-Eleven Tokyo" });
    });
    expect(autosaveHook.current.status).toBe("DIRTY");

    act(() => {
      vi.advanceTimersByTime(800);
    });
    expect(mockPatchSave).toHaveBeenCalledTimes(1);

    await act(async () => {
      await Promise.resolve();
    });
    expect(autosaveHook.current.status).toBe("SAVED");
    vi.useRealTimers();

    // 5. Confirm receipt posting with idempotency key
    vi.mocked(bffRequest).mockResolvedValueOnce({
      transactionId: "tx-uuid-123",
    });

    const confirmResult = await confirmReceipt(
      "rcpt-e2e-1",
      2,
      {
        merchantName: "7-Eleven Tokyo",
        transactionDate: "2026-09-08",
        currency: "JPY",
        totalAmount: "1500.00",
        accountId: "acc-1",
        categoryId: "cat-1",
        note: "Dinner snacks",
        items: [],
      },
      "confirm-key-1",
    );

    expect(confirmResult.transactionId).toBe("tx-uuid-123");
    expect(bffRequest).toHaveBeenCalledWith(
      "/receipts/rcpt-e2e-1/confirm",
      expect.objectContaining({
        method: "POST",
        headers: { "X-Expected-Version": "2", "X-Idempotency-Key": "confirm-key-1" },
      }),
    );
  });

  it("handles 409 conflict during two-tab concurrent confirmation gracefully", async () => {
    vi.mocked(bffRequest).mockRejectedValueOnce({
      status: 409,
      message: "Receipt is already confirmed in another session",
    });

    await expect(
      confirmReceipt(
        "rcpt-conflict",
        1,
        {
          merchantName: "Store",
          transactionDate: "2026-09-08",
          currency: "JPY",
          totalAmount: "500.00",
          accountId: "acc-1",
          categoryId: "cat-1",
          note: null,
          items: [],
        },
        "conflict-key",
      ),
    ).rejects.toEqual(
      expect.objectContaining({
        status: 409,
      }),
    );
  });
});
