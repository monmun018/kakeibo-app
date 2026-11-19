import { act, renderHook } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import {
  cancelReceipt,
  completeUpload,
  createUploadManifest,
  uploadAssetBinary,
} from "../features/receipts/api";
import { useReceiptUploadSession } from "../features/receipts/hooks/useReceiptUploadSession";
import type { StagedUploadItem } from "../features/receipts/components/UploadStagingQueue";

vi.mock("../features/receipts/api", () => ({
  cancelReceipt: vi.fn(),
  completeUpload: vi.fn(),
  createUploadManifest: vi.fn(),
  uploadAssetBinary: vi.fn(),
  generateIdempotencyKey: () => crypto.randomUUID(),
}));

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
    const { result } = renderHook(() => useReceiptUploadSession());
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
});
