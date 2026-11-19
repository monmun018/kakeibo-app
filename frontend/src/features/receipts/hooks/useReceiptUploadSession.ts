import { useRef } from "react";
import { useOptionalI18n } from "../../../components/i18n-provider";
import {
  cancelReceipt,
  completeUpload,
  createUploadManifest,
  generateIdempotencyKey,
  uploadAssetBinary,
} from "../api";
import type { UploadIntentResponse } from "../model";
import type { ProgressUpdater, StagedUploadItem } from "../components/UploadStagingQueue";

type UploadSession = {
  itemIds: string[];
  manifest: UploadIntentResponse;
  completed: Set<string>;
};

async function computeSha256(file: File): Promise<string> {
  const buffer = await file.arrayBuffer();
  // The backend verifies the uploaded bytes. LAN HTTP browsers can omit the client hint.
  if (!crypto.subtle) return "";
  const digest = await crypto.subtle.digest("SHA-256", buffer);
  return Array.from(new Uint8Array(digest), (byte) => byte.toString(16).padStart(2, "0")).join("");
}

/** Keeps upload intents stable across network retries and fences user cancellation after completion. */
export function useReceiptUploadSession() {
  const { t } = useOptionalI18n();
  const sessions = useRef(new Map<string, UploadSession>());
  const request = useRef<AbortController | null>(null);

  const cancelUpload = () => request.current?.abort();

  const executeSessionUpload = async (
    items: StagedUploadItem[],
    sameReceipt: boolean,
    updateProgress: ProgressUpdater,
    onSessionSuccess?: (receiptId: string) => void,
  ) => {
    if (request.current) return;
    const controller = new AbortController();
    request.current = controller;
    const groups = sameReceipt ? [items] : items.map((item) => [item]);
    let failed = false;

    try {
      for (const group of groups) {
        controller.signal.throwIfAborted();
        const itemIds = group.map((item) => item.id);
        const key = JSON.stringify(itemIds);

        // A changed page selection needs new intents because each intent fixes its ordinal and file metadata.
        for (const [previousKey, previous] of sessions.current) {
          if (previousKey !== key && previous.itemIds.some((id) => itemIds.includes(id))) {
            sessions.current.delete(previousKey);
            await cancelReceipt(previous.manifest.receiptId, generateIdempotencyKey());
          }
        }

        let session = sessions.current.get(key);
        try {
          if (!session) {
            const declarations = await Promise.all(
              group.map(async (item) => ({
                fileName: item.file.name,
                contentType: item.file.type,
                sizeBytes: item.file.size,
                sha256: await computeSha256(item.file),
              })),
            );
            controller.signal.throwIfAborted();
            const manifest = await createUploadManifest(declarations, generateIdempotencyKey());
            session = { itemIds, manifest, completed: new Set() };
            sessions.current.set(key, session);
          }
          controller.signal.throwIfAborted();

          for (const intent of session.manifest.intents) {
            const item = group[intent.ordinal - 1];
            if (!item) throw new Error("Upload manifest ordinal is out of range");
            if (!session.completed.has(item.id)) {
              updateProgress(item.id, { status: "uploading", progressPercent: 0 });
              await uploadAssetBinary(
                session.manifest.receiptId,
                intent.intentId,
                item.file,
                (loaded, total) => {
                  updateProgress(item.id, {
                    progressPercent: Math.min(90, Math.round((loaded / Math.max(1, total)) * 90)),
                    loadedBytes: loaded,
                    totalBytes: total,
                  });
                },
                controller.signal,
              );
              controller.signal.throwIfAborted();
              await completeUpload(session.manifest.receiptId, intent.intentId);
              controller.signal.throwIfAborted();
              session.completed.add(item.id);
            }
            updateProgress(item.id, { status: "completed", progressPercent: 100 });
          }
          sessions.current.delete(key);
          onSessionSuccess?.(session.manifest.receiptId);
        } catch (error) {
          if (controller.signal.aborted) {
            if (session) {
              sessions.current.delete(key);
              await cancelReceipt(session.manifest.receiptId, generateIdempotencyKey());
            }
            throw new DOMException(t("receiptOcr.staging.cancelled"), "AbortError");
          }
          failed = true;
          group.forEach((item) => {
            if (!session?.completed.has(item.id)) {
              updateProgress(item.id, {
                status: "failed",
                errorMessage: t("receiptOcr.upload.errors.upload"),
              });
            }
          });
        }
      }
      if (failed) throw new Error(t("receiptOcr.upload.errors.upload"));
    } finally {
      request.current = null;
    }
  };

  return { executeSessionUpload, cancelUpload };
}
