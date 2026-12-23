import { act, renderHook } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import {
  ReceiptUploadError,
  cancelReceipt,
  completeUpload,
  createUploadManifest,
  uploadAssetBinary,
} from "../features/receipts/api";
import { createReceiptImageOptimizerPool } from "../features/receipts/image-optimizer-pool";
import { useReceiptUploadSession } from "../features/receipts/hooks/useReceiptUploadSession";
import type { StagedUploadItem } from "../features/receipts/components/UploadStagingQueue";

vi.mock("../features/receipts/image-optimizer-pool", () => ({
  createReceiptImageOptimizerPool: vi.fn(),
}));

vi.mock("../features/receipts/api", async () => {
  const actual = await vi.importActual<typeof import("../features/receipts/api")>("../features/receipts/api");
  return {
    ...actual,
    cancelReceipt: vi.fn(),
    completeUpload: vi.fn(),
    createUploadManifest: vi.fn(),
    uploadAssetBinary: vi.fn(),
    generateIdempotencyKey: () => crypto.randomUUID(),
  };
});

const files = ["page-1", "page-2"].map(
  (id): StagedUploadItem => ({
    id,
    file: new File(["synthetic"], id + ".jpg", { type: "image/jpeg" }),
    status: "staged",
    loadedBytes: 0,
    totalBytes: 9,
    progressPercent: 0,
  }),
);

beforeEach(() => {
  vi.clearAllMocks();
  files.forEach(({ file }) =>
    Object.defineProperty(file, "arrayBuffer", { configurable: true, value: async () => new ArrayBuffer(9) }),
  );
  vi.stubGlobal("crypto", {
    ...crypto,
    randomUUID: () => "test-id",
    subtle: { digest: async () => new ArrayBuffer(32) },
  });
  vi.mocked(createUploadManifest).mockResolvedValue({
    receiptId: "receipt-1",
    duplicateReceiptId: null,
    intents: files.map((item, index) => ({
      intentId: item.id,
      ordinal: index + 1,
      url: "",
      headers: {},
      expiresAt: "2099-01-01",
    })),
  });
  vi.mocked(uploadAssetBinary).mockResolvedValue({
    receiptId: "receipt-1",
    intentId: "",
    status: "uploaded",
  });
  vi.mocked(completeUpload).mockResolvedValue({} as Awaited<ReturnType<typeof completeUpload>>);
  vi.mocked(cancelReceipt).mockResolvedValue({} as Awaited<ReturnType<typeof cancelReceipt>>);
  vi.mocked(createReceiptImageOptimizerPool).mockReturnValue({
    optimize: vi.fn(async (file: File) => ({
      file,
      optimized: false,
      originalBytes: file.size,
      outputBytes: file.size,
      durationMs: 0,
    })),
    cancelAll: vi.fn(),
    dispose: vi.fn(),
    activeWorkerCount: () => 0,
  });
});

afterEach(() => vi.unstubAllGlobals());

describe("receipt upload session recovery", () => {
  it("reuses the command key when the manifest response is lost", async () => {
    vi.mocked(createUploadManifest).mockRejectedValueOnce(new Error("offline"));
    const { result } = renderHook(() => useReceiptUploadSession());
    await act(async () => {
      await expect(result.current.executeSessionUpload(files, true, vi.fn())).rejects.toThrow();
      await result.current.executeSessionUpload(files, true, vi.fn());
    });
    const calls = vi.mocked(createUploadManifest).mock.calls;
    expect(calls).toHaveLength(2);
    expect(calls[1][1]).toBe(calls[0][1]);
  });

  it("renews an expired manifest returned after retry", async () => {
    const randomUUID = vi
      .fn()
      .mockReturnValueOnce("old-key")
      .mockReturnValueOnce("cancel-key")
      .mockReturnValue("new-key");
    vi.stubGlobal("crypto", { randomUUID, subtle: { digest: async () => new ArrayBuffer(32) } });
    vi.mocked(createUploadManifest).mockResolvedValueOnce({
      receiptId: "expired-receipt",
      duplicateReceiptId: null,
      intents: [{ intentId: "old", ordinal: 1, url: "", headers: {}, expiresAt: "2000-01-01" }],
    });
    const { result } = renderHook(() => useReceiptUploadSession());
    await act(async () => {
      await result.current.executeSessionUpload(files, true, vi.fn());
    });
    expect(cancelReceipt).toHaveBeenCalledWith("expired-receipt", "cancel-key");
    expect(vi.mocked(createUploadManifest).mock.calls.map((call) => call[1])).toEqual(["old-key", "new-key"]);
    expect(vi.mocked(uploadAssetBinary).mock.calls.every(([id]) => id !== "expired-receipt")).toBe(true);
  });

  it("uploads on LAN HTTP browsers that lack Web Crypto", async () => {
    vi.stubGlobal("crypto", { randomUUID: () => "test-id" });
    const { result } = renderHook(() => useReceiptUploadSession());
    await act(async () => {
      await result.current.executeSessionUpload(files, true, vi.fn());
    });
    expect(createUploadManifest).toHaveBeenCalledWith(
      expect.arrayContaining([expect.objectContaining({ sha256: "" })]),
      expect.any(String),
    );
  });

  it("cancels the created receipt if cancellation arrives during final completion", async () => {
    let finish!: () => void;
    const completion = new Promise<void>((resolve) => {
      finish = resolve;
    });
    vi.mocked(createUploadManifest).mockResolvedValueOnce({
      receiptId: "receipt-1",
      duplicateReceiptId: null,
      intents: [{ intentId: "page-1", ordinal: 1, url: "", headers: {}, expiresAt: "" }],
    });
    vi.mocked(completeUpload).mockImplementationOnce(async () => {
      await completion;
      return {} as Awaited<ReturnType<typeof completeUpload>>;
    });
    const { result } = renderHook(() => useReceiptUploadSession());
    const success = vi.fn();
    let operation!: Promise<unknown>;
    await act(async () => {
      operation = result.current
        .executeSessionUpload([files[0]], false, vi.fn(), success)
        .catch((error: Error) => error);
      await new Promise((resolve) => setTimeout(resolve, 0));
    });
    await act(async () => {
      result.current.cancelUpload();
      finish();
      const outcome = await operation;
      expect(outcome).toMatchObject({ name: "AbortError" });
    });
    expect(cancelReceipt).toHaveBeenCalledWith("receipt-1", expect.any(String));
    expect(success).not.toHaveBeenCalled();
  });

  it("uses a fresh receipt when a cancellation response is lost after completion", async () => {
    let finish!: () => void;
    const completion = new Promise<void>((resolve) => {
      finish = resolve;
    });
    vi.mocked(completeUpload).mockImplementationOnce(async () => {
      await completion;
      return {} as Awaited<ReturnType<typeof completeUpload>>;
    });
    vi.mocked(cancelReceipt).mockRejectedValueOnce(new Error("lost cancellation response"));
    const { result } = renderHook(() => useReceiptUploadSession());
    let operation!: Promise<unknown>;
    await act(async () => {
      operation = result.current.executeSessionUpload(files, true, vi.fn()).catch((error: Error) => error);
      await new Promise((resolve) => setTimeout(resolve, 0));
    });
    await act(async () => {
      result.current.cancelUpload();
      finish();
      await operation;
      await result.current.executeSessionUpload(files, true, vi.fn());
    });
    expect(createUploadManifest).toHaveBeenCalledTimes(2);
  });

  it("creates new intents when pages are reordered after a failed upload", async () => {
    vi.mocked(uploadAssetBinary).mockRejectedValueOnce(new Error("offline"));
    const { result } = renderHook(() => useReceiptUploadSession());
    await act(async () => {
      await expect(result.current.executeSessionUpload(files, true, vi.fn())).rejects.toThrow();
      await result.current.executeSessionUpload([...files].reverse(), true, vi.fn());
    });
    expect(cancelReceipt).toHaveBeenCalledWith("receipt-1", expect.any(String));
    expect(createUploadManifest).toHaveBeenCalledTimes(2);
    expect(vi.mocked(createUploadManifest).mock.calls[1][0].map((item) => item.fileName)).toEqual([
      "page-2.jpg",
      "page-1.jpg",
    ]);
  });

  it("reuses the multipage manifest and skips completed pages after a failed page is retried", async () => {
    vi.mocked(uploadAssetBinary)
      .mockResolvedValueOnce({ receiptId: "receipt-1", intentId: "page-1", status: "uploaded" })
      .mockRejectedValueOnce(new Error("offline"));
    const { result } = renderHook(() => useReceiptUploadSession({ concurrency: 1 }));
    const progress = vi.fn();
    await act(async () => {
      await expect(result.current.executeSessionUpload(files, true, progress)).rejects.toThrow();
    });
    await act(async () => {
      await result.current.executeSessionUpload(files, true, progress);
    });
    expect(createUploadManifest).toHaveBeenCalledTimes(1);
    expect(uploadAssetBinary).toHaveBeenCalledTimes(3);
    expect(vi.mocked(uploadAssetBinary).mock.calls.map((call) => call[1])).toEqual([
      "page-1",
      "page-2",
      "page-2",
    ]);
  });

  it("caps concurrent binary uploads at configured concurrency", async () => {
    const fourFiles = ["p1", "p2", "p3", "p4"].map(
      (id): StagedUploadItem => ({
        id,
        file: new File(["synthetic"], `${id}.jpg`, { type: "image/jpeg" }),
        status: "staged",
        loadedBytes: 0,
        totalBytes: 9,
        progressPercent: 0,
      }),
    );
    fourFiles.forEach(({ file }) =>
      Object.defineProperty(file, "arrayBuffer", {
        configurable: true,
        value: async () => new ArrayBuffer(9),
      }),
    );
    vi.mocked(createUploadManifest).mockResolvedValueOnce({
      receiptId: "receipt-concurrent",
      duplicateReceiptId: null,
      intents: fourFiles.map((item, idx) => ({
        intentId: item.id,
        ordinal: idx + 1,
        url: "",
        headers: {},
        expiresAt: "2099-01-01",
      })),
    });

    let active = 0;
    let peak = 0;
    vi.mocked(uploadAssetBinary).mockImplementation(async (receiptId, intentId) => {
      active++;
      peak = Math.max(peak, active);
      await new Promise((resolve) => setTimeout(resolve, 15));
      active--;
      return { receiptId, intentId, status: "uploaded" };
    });

    const { result } = renderHook(() => useReceiptUploadSession({ concurrency: 2, optimizeImages: false }));
    await act(async () => {
      await result.current.executeSessionUpload(fourFiles, true, vi.fn());
    });

    expect(peak).toBe(2);
    expect(uploadAssetBinary).toHaveBeenCalledTimes(4);
    expect(completeUpload).toHaveBeenCalledTimes(4);
  });

  it("emits preparing -> uploading (100%) -> confirming -> completed stages without 90% cap", async () => {
    vi.mocked(createUploadManifest).mockResolvedValueOnce({
      receiptId: "receipt-1",
      duplicateReceiptId: null,
      intents: [{ intentId: "page-1", ordinal: 1, url: "", headers: {}, expiresAt: "2099-01-01" }],
    });
    const stages: Array<{ stage?: string; progressPercent?: number; status?: string }> = [];
    vi.mocked(uploadAssetBinary).mockImplementationOnce(
      async (receiptId, intentId, _file, onProgress, _signal, options) => {
        onProgress?.(5, 9);
        onProgress?.(9, 9);
        options?.onTransferComplete?.();
        return { receiptId, intentId, status: "uploaded" };
      },
    );

    const { result } = renderHook(() => useReceiptUploadSession({ optimizeImages: false }));
    await act(async () => {
      await result.current.executeSessionUpload([files[0]], false, (_id, patch) => {
        stages.push({ stage: patch.stage, progressPercent: patch.progressPercent, status: patch.status });
      });
    });

    expect(stages.some((entry) => entry.stage === "preparing")).toBe(true);
    expect(stages.some((entry) => entry.stage === "uploading" && entry.progressPercent === 56)).toBe(true);
    expect(stages.some((entry) => entry.stage === "confirming" && entry.progressPercent === 100)).toBe(true);
    expect(stages.at(-1)).toMatchObject({ status: "completed", stage: "completed", progressPercent: 100 });
  });

  it.each([
    ["network", /Network error/i],
    ["timeout", /timed out/i],
    ["too_large", /too large/i],
    ["server_busy", /busy/i],
    ["unauthorized", /expired/i],
  ] as const)("maps ReceiptUploadError(%s) to localized user message", async (code, pattern) => {
    vi.mocked(createUploadManifest).mockResolvedValueOnce({
      receiptId: "receipt-1",
      duplicateReceiptId: null,
      intents: [{ intentId: "page-1", ordinal: 1, url: "", headers: {}, expiresAt: "2099-01-01" }],
    });
    vi.mocked(uploadAssetBinary).mockRejectedValueOnce(new ReceiptUploadError(code, "raw"));
    const progress = vi.fn();
    const { result } = renderHook(() => useReceiptUploadSession({ optimizeImages: false }));
    await act(async () => {
      await expect(result.current.executeSessionUpload([files[0]], false, progress)).rejects.toThrow(pattern);
    });
    const failedCall = progress.mock.calls.find(([, patch]) => patch.status === "failed");
    expect(failedCall?.[1].errorCode).toBe(code);
    expect(failedCall?.[1].errorMessage).toMatch(pattern);
  });

  it("caches prepared file hash across retries so failed uploads do not re-hash", async () => {
    const digest = vi.fn().mockResolvedValue(new ArrayBuffer(32));
    vi.stubGlobal("crypto", { randomUUID: () => "test-id", subtle: { digest } });
    vi.mocked(createUploadManifest).mockResolvedValueOnce({
      receiptId: "receipt-1",
      duplicateReceiptId: null,
      intents: [{ intentId: "page-1", ordinal: 1, url: "", headers: {}, expiresAt: "2099-01-01" }],
    });
    vi.mocked(uploadAssetBinary)
      .mockRejectedValueOnce(new ReceiptUploadError("network", "offline"))
      .mockResolvedValueOnce({ receiptId: "receipt-1", intentId: "page-1", status: "uploaded" });

    const { result } = renderHook(() => useReceiptUploadSession({ optimizeImages: false }));
    await act(async () => {
      await expect(result.current.executeSessionUpload([files[0]], false, vi.fn())).rejects.toThrow();
      await result.current.executeSessionUpload([files[0]], false, vi.fn());
    });

    expect(digest).toHaveBeenCalledTimes(1);
  });

  it("does not reuse cached preparation when a new File instance replaces the same item id", async () => {
    const digest = vi.fn().mockResolvedValue(new ArrayBuffer(32));
    vi.stubGlobal("crypto", { randomUUID: () => "test-id", subtle: { digest } });
    vi.mocked(createUploadManifest).mockResolvedValue({
      receiptId: "receipt-1",
      duplicateReceiptId: null,
      intents: [{ intentId: "page-1", ordinal: 1, url: "", headers: {}, expiresAt: "2099-01-01" }],
    });
    vi.mocked(uploadAssetBinary)
      .mockRejectedValueOnce(new ReceiptUploadError("network", "offline"))
      .mockResolvedValueOnce({ receiptId: "receipt-1", intentId: "page-1", status: "uploaded" });

    const replacementFile = new File(["different"], "p1.jpg", { type: "image/jpeg" });
    Object.defineProperty(replacementFile, "arrayBuffer", {
      configurable: true,
      value: async () => new ArrayBuffer(9),
    });
    const replacementItem: StagedUploadItem = { ...files[0], file: replacementFile };

    const { result } = renderHook(() => useReceiptUploadSession({ optimizeImages: false }));
    await act(async () => {
      await expect(result.current.executeSessionUpload([files[0]], false, vi.fn())).rejects.toThrow();
      await result.current.executeSessionUpload([replacementItem], false, vi.fn());
    });

    expect(digest).toHaveBeenCalledTimes(2);
  });

  it("bounds image preparation concurrency at 2 across a 4-page receipt", async () => {
    const fourFiles = ["p1", "p2", "p3", "p4"].map(
      (id): StagedUploadItem => ({
        id,
        file: new File(["synthetic"], `${id}.jpg`, { type: "image/jpeg" }),
        status: "staged",
        loadedBytes: 0,
        totalBytes: 9,
        progressPercent: 0,
      }),
    );
    fourFiles.forEach(({ file }) =>
      Object.defineProperty(file, "arrayBuffer", {
        configurable: true,
        value: async () => new ArrayBuffer(9),
      }),
    );
    vi.mocked(createUploadManifest).mockResolvedValueOnce({
      receiptId: "receipt-prep",
      duplicateReceiptId: null,
      intents: fourFiles.map((item, idx) => ({
        intentId: item.id,
        ordinal: idx + 1,
        url: "",
        headers: {},
        expiresAt: "2099-01-01",
      })),
    });

    let active = 0;
    let peak = 0;
    const optimize = vi.fn(async (file: File) => {
      active++;
      peak = Math.max(peak, active);
      await new Promise((resolve) => setTimeout(resolve, 15));
      active--;
      return { file, optimized: false, originalBytes: file.size, outputBytes: file.size, durationMs: 15 };
    });
    vi.mocked(createReceiptImageOptimizerPool).mockReturnValueOnce({
      optimize,
      cancelAll: vi.fn(),
      dispose: vi.fn(),
      activeWorkerCount: () => 0,
    });

    const { result } = renderHook(() => useReceiptUploadSession({ concurrency: 2, optimizeImages: true }));
    await act(async () => {
      await result.current.executeSessionUpload(fourFiles, true, vi.fn());
    });

    expect(peak).toBe(2);
    expect(optimize).toHaveBeenCalledTimes(4);
  });

  it("cancels in-flight optimizer workers during preparing without creating a manifest", async () => {
    const cancelAll = vi.fn();
    const optimize = vi.fn(
      (_file: File, _options: unknown, signal?: AbortSignal) =>
        new Promise<never>((_resolve, reject) => {
          signal?.addEventListener("abort", () => reject(new DOMException("Aborted", "AbortError")));
        }),
    );
    vi.mocked(createReceiptImageOptimizerPool).mockReturnValueOnce({
      optimize,
      cancelAll,
      dispose: vi.fn(),
      activeWorkerCount: () => 1,
    });

    const { result } = renderHook(() => useReceiptUploadSession({ optimizeImages: true }));
    let op!: Promise<unknown>;
    await act(async () => {
      op = result.current.executeSessionUpload([files[0]], false, vi.fn()).catch((error: Error) => error);
      await new Promise((resolve) => setTimeout(resolve, 0));
    });
    await act(async () => {
      result.current.cancelUpload();
      const outcome = await op;
      expect(outcome).toMatchObject({ name: "AbortError" });
    });

    expect(cancelAll).toHaveBeenCalledTimes(1);
    expect(createUploadManifest).not.toHaveBeenCalled();
  });
});
