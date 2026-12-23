export type UploadStageMetric = {
  itemId?: string;
  stage: "item" | "session";
  prepareMs: number;
  hashMs: number;
  manifestMs: number;
  transferMs: number;
  serverWaitMs: number;
  completeMs: number;
  totalUploadConfirmedMs: number;
  originalBytes: number;
  uploadedBytes: number;
  optimized: boolean;
  assetCount: number;
  concurrency: number;
  jsHeapUsedBytes?: number;
  recordedAt: string;
};

type TelemetrySink = (metric: UploadStageMetric) => void;

declare global {
  var __kakeiboReceiptUploadMetrics: UploadStageMetric[] | undefined;
}

const listeners = new Set<TelemetrySink>();

export function subscribeUploadTelemetry(listener: TelemetrySink): () => void {
  listeners.add(listener);
  return () => {
    listeners.delete(listener);
  };
}

export function readJsHeapUsedBytes(): number | undefined {
  if (typeof performance === "undefined") return undefined;
  const mem = (performance as Performance & { memory?: { usedJSHeapSize?: number } }).memory;
  return typeof mem?.usedJSHeapSize === "number" ? mem.usedJSHeapSize : undefined;
}

/**
 * Publishes privacy-safe upload timing metrics (no filenames, bytes, or financial content)
 * to registered listeners and an opt-in browser buffer for automated benchmarks.
 */
export function recordUploadMetric(metric: Omit<UploadStageMetric, "recordedAt" | "jsHeapUsedBytes">): void {
  const entry: UploadStageMetric = {
    ...metric,
    jsHeapUsedBytes: readJsHeapUsedBytes(),
    recordedAt: new Date().toISOString(),
  };

  if (typeof globalThis !== "undefined" && Array.isArray(globalThis.__kakeiboReceiptUploadMetrics)) {
    globalThis.__kakeiboReceiptUploadMetrics.push(entry);
  }

  for (const listener of listeners) {
    listener(entry);
  }
}
