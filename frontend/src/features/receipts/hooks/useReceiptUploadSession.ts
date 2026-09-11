import { useState, useRef, useCallback } from "react";
import { createUploadManifest, uploadAssetBinary, completeUpload } from "../api";
import type { UploadAssetDeclaration, UploadIntentResponse } from "../model";
import type { StagedUploadItem, ProgressUpdater } from "../components/UploadStagingQueue";

async function computeSha256(file: File): Promise<string> {
  try {
    const buffer = await file.arrayBuffer();
    const hashBuffer = await crypto.subtle.digest("SHA-256", buffer);
    const hashArray = Array.from(new Uint8Array(hashBuffer));
    return hashArray.map((b) => b.toString(16).padStart(2, "0")).join("");
  } catch {
    return `sha256-fallback-${Date.now()}-${file.size}`;
  }
}

export interface SessionAssetMapping {
  itemId: string;
  ordinal: number;
  intentId: string;
}

export function useReceiptUploadSession() {
  const [activeReceiptId, setActiveReceiptId] = useState<string | null>(null);
  const activeReceiptIdRef = useRef<string | null>(null);
  const assetMappingsRef = useRef<SessionAssetMapping[]>([]);
  const abortControllerRef = useRef<AbortController | null>(null);

  const cancelUpload = useCallback(() => {
    if (abortControllerRef.current) {
      abortControllerRef.current.abort();
      abortControllerRef.current = null;
    }
  }, []);

  const resetSession = useCallback(() => {
    cancelUpload();
    setActiveReceiptId(null);
    activeReceiptIdRef.current = null;
    assetMappingsRef.current = [];
  }, [cancelUpload]);

  const executeSessionUpload = useCallback(
    async (
      items: StagedUploadItem[],
      sameReceipt: boolean,
      updateProgress: ProgressUpdater,
      onSessionSuccess?: (receiptId: string) => void,
    ) => {
      const abortController = new AbortController();
      abortControllerRef.current = abortController;

      try {
        if (sameReceipt) {
          let receiptId = activeReceiptIdRef.current;
          let mappings = assetMappingsRef.current;

          // Step 1: Initialize manifest if not already created for this session
          if (!receiptId || mappings.length === 0) {
            const declarations: UploadAssetDeclaration[] = await Promise.all(
              items.map(async (item) => ({
                fileName: item.file.name,
                contentType: item.file.type || "image/jpeg",
                sizeBytes: item.file.size,
                sha256: await computeSha256(item.file),
              })),
            );

            const idempotencyKey = `upload-multi-${Date.now()}-${Math.random().toString(36).slice(2, 7)}`;
            const manifest: UploadIntentResponse = await createUploadManifest(
              declarations,
              idempotencyKey,
            );

            receiptId = manifest.receiptId;
            activeReceiptIdRef.current = receiptId;
            setActiveReceiptId(receiptId);

            mappings = manifest.intents.map((intent) => {
              const matchedItem = items[intent.ordinal - 1] || items[0];
              return {
                itemId: matchedItem.id,
                ordinal: intent.ordinal,
                intentId: intent.intentId,
              };
            });
            assetMappingsRef.current = mappings;
          }

          // Step 2: Upload each uncompleted item on the same receipt
          let failedAny = false;
          for (let i = 0; i < mappings.length; i++) {
            if (abortController.signal.aborted) {
              throw new DOMException("Aborted", "AbortError");
            }

            const mapping = mappings[i];
            const item = items.find((it) => it.id === mapping.itemId) || items[i];
            if (!item || item.status === "completed") {
              continue;
            }

            try {
              updateProgress(item.id, { progressPercent: 10, status: "uploading" });
              await uploadAssetBinary(
                receiptId,
                mapping.intentId,
                item.file,
                (loaded, total) => {
                  const percent = Math.min(Math.round((loaded / total) * 90), 90);
                  updateProgress(item.id, {
                    progressPercent: percent,
                    loadedBytes: loaded,
                    totalBytes: total,
                  });
                },
                abortController.signal,
              );

              updateProgress(item.id, { progressPercent: 95 });
              await completeUpload(receiptId, mapping.intentId);
              updateProgress(item.id, { progressPercent: 100, status: "completed" });
            } catch (err: any) {
              if (err.name === "AbortError") {
                updateProgress(item.id, { status: "cancelled", errorMessage: "Đã hủy tải lên" });
                throw err;
              }
              failedAny = true;
              updateProgress(item.id, {
                status: "failed",
                errorMessage: err?.message || "Tải lên trang này thất bại",
              });

              // Mark subsequent pending items as failed due to prior step failure
              for (let j = i + 1; j < mappings.length; j++) {
                const pendingMapping = mappings[j];
                const pendingItem = items.find((it) => it.id === pendingMapping.itemId) || items[j];
                if (pendingItem && pendingItem.status !== "completed") {
                  updateProgress(pendingItem.id, {
                    status: "failed",
                    errorMessage: "Bị hủy do trang trước tải lên thất bại",
                  });
                }
              }
              break;
            }
          }

          if (failedAny) {
            throw new Error("Một số trang tải lên thất bại. Bạn có thể thử lại để tiếp tục trên cùng hóa đơn.");
          } else {
            // All pages completed: session finished
            const completedReceiptId = receiptId;
            resetSession();
            onSessionSuccess?.(completedReceiptId);
          }
        } else {
          // Individual file uploads (single-page mode)
          let failedAny = false;
          for (const item of items) {
            if (abortController.signal.aborted) {
              throw new DOMException("Aborted", "AbortError");
            }
            if (item.status === "completed") continue;

            try {
              updateProgress(item.id, { progressPercent: 10, status: "uploading" });
              const sha256 = await computeSha256(item.file);
              const decl: UploadAssetDeclaration = {
                fileName: item.file.name,
                contentType: item.file.type || "image/jpeg",
                sizeBytes: item.file.size,
                sha256,
              };

              const idempotencyKey = `upload-single-${Date.now()}-${Math.random().toString(36).slice(2, 7)}`;
              const manifest = await createUploadManifest([decl], idempotencyKey);
              const intent = manifest.intents[0];

              await uploadAssetBinary(
                manifest.receiptId,
                intent.intentId,
                item.file,
                (loaded, total) => {
                  const percent = Math.min(Math.round((loaded / total) * 90), 90);
                  updateProgress(item.id, {
                    progressPercent: percent,
                    loadedBytes: loaded,
                    totalBytes: total,
                  });
                },
                abortController.signal,
              );

              updateProgress(item.id, { progressPercent: 95 });
              await completeUpload(manifest.receiptId, intent.intentId);
              updateProgress(item.id, { progressPercent: 100, status: "completed" });
            } catch (err: any) {
              if (err.name === "AbortError") {
                updateProgress(item.id, { status: "cancelled", errorMessage: "Đã hủy tải lên" });
                throw err;
              }
              failedAny = true;
              updateProgress(item.id, {
                status: "failed",
                errorMessage: err?.message || "Tải lên tệp này thất bại",
              });
            }
          }

          if (failedAny) {
            throw new Error("Một số hóa đơn tải lên thất bại");
          }
        }
      } finally {
        abortControllerRef.current = null;
      }
    },
    [resetSession],
  );

  return {
    activeReceiptId,
    executeSessionUpload,
    cancelUpload,
    resetSession,
  };
}
