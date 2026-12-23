import { useCallback, useRef, useSyncExternalStore } from "react";
import { useOptionalI18n } from "../../../components/i18n-provider";
import {
  ReceiptUploadError,
  cancelReceipt,
  completeUpload,
  createUploadManifest,
  generateIdempotencyKey,
  uploadAssetBinary,
  type ReceiptUploadErrorCode,
} from "../api";
import type { ImageOptimizeOptions } from "../image-optimizer";
import { createReceiptImageOptimizerPool, type ReceiptImageOptimizerPool } from "../image-optimizer-pool";
import type { UploadIntentResponse } from "../model";
import { recordUploadMetric } from "../upload-telemetry";
import type { ProgressUpdater, StagedUploadItem } from "../components/UploadStagingQueue";

type UploadSession = {
  itemIds: string[];
  manifest: UploadIntentResponse;
  completed: Set<string>;
};

type PreparedAsset = {
  file: File;
  sha256: string;
  originalBytes: number;
  outputBytes: number;
  optimized: boolean;
  prepareMs: number;
  hashMs: number;
};

export type UseReceiptUploadSessionOptions = {
  concurrency?: number;
  optimizeImages?: boolean;
  imageOptimizeOptions?: ImageOptimizeOptions;
};

export const DEFAULT_UPLOAD_CONCURRENCY = 2;

function hasExpiredIntents(session: UploadSession): boolean {
  return session.manifest.intents.some((intent) => {
    const itemId = session.itemIds[intent.ordinal - 1];
    return !session.completed.has(itemId) && Date.parse(intent.expiresAt) <= Date.now();
  });
}

async function computeSha256(file: File): Promise<string> {
  const buffer = await file.arrayBuffer();
  // The backend verifies the uploaded bytes. LAN HTTP browsers can omit the client hint.
  if (!crypto.subtle) return "";
  const digest = await crypto.subtle.digest("SHA-256", buffer);
  return Array.from(new Uint8Array(digest), (byte) => byte.toString(16).padStart(2, "0")).join("");
}

function nowMs(): number {
  return typeof performance !== "undefined" ? performance.now() : Date.now();
}

async function runBoundedPool<T>(
  items: readonly T[],
  concurrency: number,
  worker: (item: T, index: number) => Promise<void>,
  signal: AbortSignal,
): Promise<void> {
  const limit = Math.max(1, Math.min(concurrency, items.length || 1));
  let cursor = 0;

  const runners = Array.from({ length: limit }, async () => {
    while (true) {
      if (signal.aborted) return;
      const index = cursor++;
      if (index >= items.length) return;
      await worker(items[index], index);
    }
  });

  await Promise.all(runners);
}

function resolveErrorCode(error: unknown): ReceiptUploadErrorCode {
  if (error instanceof ReceiptUploadError) return error.code;
  return "unknown";
}

function translateUploadError(
  error: unknown,
  t: (key: string, params?: Record<string, string | number>) => string,
): { code: ReceiptUploadErrorCode; message: string } {
  const code = resolveErrorCode(error);
  switch (code) {
    case "network":
      return { code, message: t("receiptOcr.upload.errors.network") };
    case "timeout":
      return { code, message: t("receiptOcr.upload.errors.timeout") };
    case "too_large":
      return { code, message: t("receiptOcr.upload.errors.tooLarge") };
    case "server_busy":
      return { code, message: t("receiptOcr.upload.errors.serverBusy") };
    case "unauthorized":
      return { code, message: t("receiptOcr.upload.errors.sessionExpired") };
    default:
      return { code, message: t("receiptOcr.upload.errors.upload") };
  }
}

/**
 * Coordinates image preparation, manifest idempotency, bounded concurrent transfers,
 * staged progress updates, and targeted retries for receipt uploads.
 */
export function useReceiptUploadSession(options: UseReceiptUploadSessionOptions = {}) {
  const { t } = useOptionalI18n();
  const concurrency = options.concurrency ?? DEFAULT_UPLOAD_CONCURRENCY;
  const optimizeImages = options.optimizeImages ?? true;
  const imageOptimizeOptions = options.imageOptimizeOptions;

  const manifestKeys = useRef(new Map<string, string>());
  const sessions = useRef(new Map<string, UploadSession>());
  const preparedCache = useRef(new WeakMap<File, PreparedAsset>());
  const optimizerPoolRef = useRef<ReceiptImageOptimizerPool | null>(null);
  const request = useRef<AbortController | null>(null);

  const getOptimizerPool = (): ReceiptImageOptimizerPool => {
    if (!optimizerPoolRef.current) {
      optimizerPoolRef.current = createReceiptImageOptimizerPool({ concurrency });
    }
    return optimizerPoolRef.current;
  };

  const subscribePoolCleanup = useCallback(() => {
    return () => {
      optimizerPoolRef.current?.dispose();
      optimizerPoolRef.current = null;
    };
  }, []);
  useSyncExternalStore(
    subscribePoolCleanup,
    () => null,
    () => null,
  );

  const cancelUpload = () => {
    request.current?.abort();
    optimizerPoolRef.current?.cancelAll();
  };

  const prepareAsset = async (item: StagedUploadItem, signal: AbortSignal): Promise<PreparedAsset> => {
    signal.throwIfAborted();
    const cached = preparedCache.current.get(item.file);
    if (cached && cached.originalBytes === item.file.size) {
      return cached;
    }

    let preparedFile = item.file;
    let optimized = false;
    let prepareMs = 0;

    if (optimizeImages) {
      const opt = await getOptimizerPool().optimize(item.file, imageOptimizeOptions, signal);
      preparedFile = opt.file;
      optimized = opt.optimized;
      prepareMs = opt.durationMs;
    }

    signal.throwIfAborted();
    const hashStarted = nowMs();
    const sha256 = await computeSha256(preparedFile);
    const hashMs = Math.max(0, nowMs() - hashStarted);

    const result: PreparedAsset = {
      file: preparedFile,
      sha256,
      originalBytes: item.file.size,
      outputBytes: preparedFile.size,
      optimized,
      prepareMs,
      hashMs,
    };
    preparedCache.current.set(item.file, result);
    return result;
  };

  const executeSessionUpload = async (
    items: StagedUploadItem[],
    sameReceipt: boolean,
    updateProgress: ProgressUpdater,
    onSessionSuccess?: (receiptId: string) => void,
  ) => {
    if (request.current) return;
    const controller = new AbortController();
    request.current = controller;
    const sessionStarted = nowMs();
    const groups = sameReceipt ? [items] : items.map((item) => [item]);
    let failed = false;
    let firstErrorMessage = t("receiptOcr.upload.errors.upload");
    let sessionUploadedBytes = 0;

    const processGroup = async (group: StagedUploadItem[]) => {
      controller.signal.throwIfAborted();
      const itemIds = group.map((item) => item.id);
      const key = JSON.stringify(itemIds);

      // A changed page selection needs new intents because each intent fixes its ordinal and file metadata.
      for (const [previousKey, previous] of sessions.current) {
        if (previousKey !== key && previous.itemIds.some((id) => itemIds.includes(id))) {
          sessions.current.delete(previousKey);
          manifestKeys.current.delete(previousKey);
          await cancelReceipt(previous.manifest.receiptId, generateIdempotencyKey());
        }
      }

      let session = sessions.current.get(key);
      let manifestMs = 0;
      try {
        if (session && hasExpiredIntents(session)) {
          await cancelReceipt(session.manifest.receiptId, generateIdempotencyKey());
          sessions.current.delete(key);
          manifestKeys.current.delete(key);
          session = undefined;
        }

        const preparedMap = new Map<string, PreparedAsset>();
        if (!session) {
          for (const item of group) {
            updateProgress(item.id, {
              status: "uploading",
              stage: "preparing",
              progressPercent: 0,
              errorMessage: undefined,
              errorCode: undefined,
            });
          }

          const preparedList: PreparedAsset[] = new Array(group.length);
          await runBoundedPool(
            group,
            concurrency,
            async (item, index) => {
              const prepared = await prepareAsset(item, controller.signal);
              preparedMap.set(item.id, prepared);
              preparedList[index] = prepared;
            },
            controller.signal,
          );
          controller.signal.throwIfAborted();

          const declarations = preparedList.map((prepared) => ({
            fileName: prepared.file.name,
            contentType: prepared.file.type,
            sizeBytes: prepared.file.size,
            sha256: prepared.sha256,
          }));
          const manifestKey = manifestKeys.current.get(key) ?? generateIdempotencyKey();
          manifestKeys.current.set(key, manifestKey);
          const manifestStart = nowMs();
          const manifest = await createUploadManifest(declarations, manifestKey);
          manifestMs = Math.max(0, nowMs() - manifestStart);
          session = { itemIds, manifest, completed: new Set() };

          if (hasExpiredIntents(session)) {
            await cancelReceipt(manifest.receiptId, generateIdempotencyKey());
            const renewedKey = generateIdempotencyKey();
            manifestKeys.current.set(key, renewedKey);
            const renewStart = nowMs();
            const renewed = await createUploadManifest(declarations, renewedKey);
            manifestMs += Math.max(0, nowMs() - renewStart);
            session = { itemIds, manifest: renewed, completed: new Set() };
          }
          sessions.current.set(key, session);
        } else {
          await runBoundedPool(
            group,
            concurrency,
            async (item) => {
              if (!session?.completed.has(item.id)) {
                preparedMap.set(item.id, await prepareAsset(item, controller.signal));
              }
            },
            controller.signal,
          );
        }
        controller.signal.throwIfAborted();

        const activeSession = session;
        await runBoundedPool(
          activeSession.manifest.intents,
          concurrency,
          async (intent) => {
            const item = group[intent.ordinal - 1];
            if (!item) throw new Error("Upload manifest ordinal is out of range");
            if (activeSession.completed.has(item.id)) {
              updateProgress(item.id, {
                status: "completed",
                stage: "completed",
                progressPercent: 100,
              });
              return;
            }

            const prepared = preparedMap.get(item.id) ?? (await prepareAsset(item, controller.signal));
            const uploadStarted = nowMs();
            let transferEndedAt = uploadStarted;

            updateProgress(item.id, {
              status: "uploading",
              stage: "uploading",
              progressPercent: 0,
              loadedBytes: 0,
              totalBytes: prepared.outputBytes,
              optimizedBytes: prepared.optimized ? prepared.outputBytes : undefined,
              errorMessage: undefined,
              errorCode: undefined,
            });

            try {
              await uploadAssetBinary(
                activeSession.manifest.receiptId,
                intent.intentId,
                prepared.file,
                (loaded, total) => {
                  const pct = Math.min(100, Math.round((loaded / Math.max(1, total)) * 100));
                  updateProgress(item.id, {
                    stage: pct >= 100 ? "confirming" : "uploading",
                    progressPercent: pct,
                    loadedBytes: loaded,
                    totalBytes: total,
                  });
                },
                controller.signal,
                {
                  onTransferComplete: () => {
                    transferEndedAt = nowMs();
                    updateProgress(item.id, {
                      stage: "confirming",
                      progressPercent: 100,
                      loadedBytes: prepared.outputBytes,
                      totalBytes: prepared.outputBytes,
                    });
                  },
                },
              );
              const binaryFinishedAt = nowMs();
              controller.signal.throwIfAborted();

              updateProgress(item.id, { stage: "confirming", progressPercent: 100 });
              const completeStarted = nowMs();
              await completeUpload(activeSession.manifest.receiptId, intent.intentId);
              const completeMs = Math.max(0, nowMs() - completeStarted);
              controller.signal.throwIfAborted();

              activeSession.completed.add(item.id);
              sessionUploadedBytes += prepared.outputBytes;
              preparedCache.current.delete(item.file);
              updateProgress(item.id, {
                status: "completed",
                stage: "completed",
                progressPercent: 100,
                loadedBytes: prepared.outputBytes,
                totalBytes: prepared.outputBytes,
              });

              const transferMs = Math.max(0, transferEndedAt - uploadStarted);
              const serverWaitMs = Math.max(0, binaryFinishedAt - transferEndedAt);
              recordUploadMetric({
                itemId: item.id,
                stage: "item",
                prepareMs: Math.round(prepared.prepareMs),
                hashMs: Math.round(prepared.hashMs),
                manifestMs: Math.round(manifestMs),
                transferMs: Math.round(transferMs),
                serverWaitMs: Math.round(serverWaitMs),
                completeMs: Math.round(completeMs),
                totalUploadConfirmedMs: Math.round(
                  prepared.prepareMs + prepared.hashMs + manifestMs + (nowMs() - uploadStarted),
                ),
                originalBytes: prepared.originalBytes,
                uploadedBytes: prepared.outputBytes,
                optimized: prepared.optimized,
                assetCount: group.length,
                concurrency,
              });
            } catch (itemError) {
              if (controller.signal.aborted) throw itemError;
              const translated = translateUploadError(itemError, t);
              failed = true;
              firstErrorMessage = translated.message;
              updateProgress(item.id, {
                status: "failed",
                stage: "failed",
                errorCode: translated.code,
                errorMessage: translated.message,
              });
            }
          },
          controller.signal,
        );

        controller.signal.throwIfAborted();
        if (activeSession.completed.size === activeSession.manifest.intents.length) {
          sessions.current.delete(key);
          manifestKeys.current.delete(key);
          onSessionSuccess?.(activeSession.manifest.receiptId);
        }
      } catch (error) {
        if (controller.signal.aborted) {
          if (session) {
            sessions.current.delete(key);
            manifestKeys.current.delete(key);
            await cancelReceipt(session.manifest.receiptId, generateIdempotencyKey());
          }
          throw new DOMException(t("receiptOcr.staging.cancelled"), "AbortError");
        }
        const translated = translateUploadError(error, t);
        failed = true;
        firstErrorMessage = translated.message;
        group.forEach((item) => {
          if (!session?.completed.has(item.id)) {
            updateProgress(item.id, {
              status: "failed",
              stage: "failed",
              errorCode: translated.code,
              errorMessage: translated.message,
            });
          }
        });
      }
    };

    try {
      await runBoundedPool(groups, concurrency, processGroup, controller.signal);
      if (controller.signal.aborted) {
        throw new DOMException(t("receiptOcr.staging.cancelled"), "AbortError");
      }
      recordUploadMetric({
        stage: "session",
        prepareMs: 0,
        hashMs: 0,
        manifestMs: 0,
        transferMs: 0,
        serverWaitMs: 0,
        completeMs: 0,
        totalUploadConfirmedMs: Math.round(nowMs() - sessionStarted),
        originalBytes: items.reduce((sum, item) => sum + item.file.size, 0),
        uploadedBytes:
          sessionUploadedBytes > 0
            ? sessionUploadedBytes
            : items.reduce((sum, item) => sum + (item.optimizedBytes ?? item.file.size), 0),
        optimized: optimizeImages,
        assetCount: items.length,
        concurrency,
      });
      if (failed) throw new Error(firstErrorMessage);
    } finally {
      request.current = null;
    }
  };

  return { executeSessionUpload, cancelUpload };
}
