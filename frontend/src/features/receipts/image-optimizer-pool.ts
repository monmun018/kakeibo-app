import {
  DEFAULT_JPEG_QUALITY,
  DEFAULT_MAX_EDGE_PX,
  DEFAULT_MIN_SAVINGS_RATIO,
  DEFAULT_SKIP_BELOW_BYTES,
  OPTIMIZABLE_MIME_TYPES,
  optimizeReceiptImage,
  toJpegFileName,
  type ImageOptimizeOptions,
  type OptimizedReceiptImage,
} from "./image-optimizer";

export type ImageOptimizerWorkerRequest = {
  id: number;
  file: File;
  maxEdgePx: number;
  quality: number;
  skipBelowBytes: number;
  minSavingsRatio: number;
};

export type ImageOptimizerWorkerResponse =
  | { id: number; unsupported: true }
  | {
      id: number;
      unsupported?: false;
      optimized: false;
      width?: number;
      height?: number;
      durationMs: number;
    }
  | {
      id: number;
      unsupported?: false;
      optimized: true;
      buffer: ArrayBuffer;
      width: number;
      height: number;
      durationMs: number;
    };

export type WorkerLike = {
  onmessage: ((event: MessageEvent<ImageOptimizerWorkerResponse>) => void) | null;
  onerror: ((event: ErrorEvent) => void) | null;
  postMessage: (message: ImageOptimizerWorkerRequest) => void;
  terminate: () => void;
};

export type ReceiptImageOptimizerPoolConfig = {
  concurrency?: number;
  idleTimeoutMs?: number;
  workerFactory?: () => WorkerLike;
};

export type ReceiptImageOptimizerPool = {
  optimize: (
    file: File,
    options?: ImageOptimizeOptions,
    signal?: AbortSignal,
  ) => Promise<OptimizedReceiptImage>;
  cancelAll: () => void;
  dispose: () => void;
  activeWorkerCount: () => number;
};

type QueuedJob = {
  id: number;
  file: File;
  options: Required<ImageOptimizeOptions>;
  signal?: AbortSignal;
  resolve: (value: OptimizedReceiptImage) => void;
  reject: (reason?: unknown) => void;
  cleanupAbort: () => void;
};

type ManagedWorker = {
  worker: WorkerLike;
  job: QueuedJob | null;
};

export const DEFAULT_OPTIMIZER_POOL_CONCURRENCY = 2;
export const DEFAULT_WORKER_IDLE_TIMEOUT_MS = 30_000;
export const RECEIPT_IMAGE_OPTIMIZER_WORKER_PATH = "/workers/receipt-image-optimizer.worker.js";

function abortError(): DOMException {
  return new DOMException("Aborted", "AbortError");
}

function nowMs(): number {
  return typeof performance !== "undefined" ? performance.now() : Date.now();
}

function defaultWorkerFactory(): WorkerLike {
  return new Worker(RECEIPT_IMAGE_OPTIMIZER_WORKER_PATH) as unknown as WorkerLike;
}

function canAttemptWorkers(hasCustomFactory: boolean): boolean {
  if (hasCustomFactory) return true;
  return (
    typeof Worker !== "undefined" &&
    typeof OffscreenCanvas !== "undefined" &&
    typeof createImageBitmap === "function"
  );
}

function normalizeOptions(options: ImageOptimizeOptions = {}): Required<ImageOptimizeOptions> {
  return {
    maxEdgePx: options.maxEdgePx ?? DEFAULT_MAX_EDGE_PX,
    quality: options.quality ?? DEFAULT_JPEG_QUALITY,
    skipBelowBytes: options.skipBelowBytes ?? DEFAULT_SKIP_BELOW_BYTES,
    minSavingsRatio: options.minSavingsRatio ?? DEFAULT_MIN_SAVINGS_RATIO,
  };
}

/**
 * Runs native `createImageBitmap` + `OffscreenCanvas` image optimization inside a bounded
 * Web Worker pool, with automatic main-thread fallback and immediate worker termination
 * on cancellation or unmount.
 */
export function createReceiptImageOptimizerPool(
  config: ReceiptImageOptimizerPoolConfig = {},
): ReceiptImageOptimizerPool {
  const maxConcurrency = Math.max(1, config.concurrency ?? DEFAULT_OPTIMIZER_POOL_CONCURRENCY);
  const idleTimeoutMs = config.idleTimeoutMs ?? DEFAULT_WORKER_IDLE_TIMEOUT_MS;
  const hasCustomFactory = typeof config.workerFactory === "function";
  const workerFactory = config.workerFactory ?? defaultWorkerFactory;

  let nextJobId = 1;
  let activeCount = 0;
  let workerUnavailable = !canAttemptWorkers(hasCustomFactory);
  let idleTimer: ReturnType<typeof setTimeout> | null = null;

  const queue: QueuedJob[] = [];
  const workers = new Set<ManagedWorker>();
  const idleWorkers: ManagedWorker[] = [];

  const clearIdleTimer = () => {
    if (idleTimer !== null) {
      clearTimeout(idleTimer);
      idleTimer = null;
    }
  };

  const terminateWorker = (entry: ManagedWorker) => {
    workers.delete(entry);
    const idleIdx = idleWorkers.indexOf(entry);
    if (idleIdx >= 0) idleWorkers.splice(idleIdx, 1);
    entry.worker.onmessage = null;
    entry.worker.onerror = null;
    try {
      entry.worker.terminate();
    } catch {
      // Ignore already-terminated worker cleanup errors.
    }
  };

  const terminateAllWorkers = () => {
    clearIdleTimer();
    for (const entry of Array.from(workers)) {
      terminateWorker(entry);
    }
  };

  const scheduleIdleCleanup = () => {
    if (activeCount > 0 || queue.length > 0 || workers.size === 0 || idleTimeoutMs <= 0) {
      return;
    }
    clearIdleTimer();
    idleTimer = setTimeout(() => {
      idleTimer = null;
      if (activeCount === 0 && queue.length === 0) {
        terminateAllWorkers();
      }
    }, idleTimeoutMs);
  };

  const finishJobSlot = () => {
    activeCount = Math.max(0, activeCount - 1);
    drain();
    scheduleIdleCleanup();
  };

  const runOnMainThread = async (job: QueuedJob) => {
    if (job.signal?.aborted) {
      job.cleanupAbort();
      job.reject(abortError());
      finishJobSlot();
      return;
    }
    try {
      const result = await optimizeReceiptImage(job.file, job.options);
      job.cleanupAbort();
      if (job.signal?.aborted) {
        job.reject(abortError());
      } else {
        job.resolve(result);
      }
    } catch (error) {
      job.cleanupAbort();
      job.reject(error);
    } finally {
      finishJobSlot();
    }
  };

  const fallbackAllToMainThread = (failedEntry: ManagedWorker | null, jobToRetry: QueuedJob | null) => {
    workerUnavailable = true;
    const jobsToRun: QueuedJob[] = [];
    if (jobToRetry) {
      jobsToRun.push(jobToRetry);
    }
    for (const entry of workers) {
      if (entry !== failedEntry && entry.job) {
        const displaced = entry.job;
        entry.job = null;
        displaced.cleanupAbort();
        displaced.cleanupAbort = () => {};
        jobsToRun.push(displaced);
      }
    }
    terminateAllWorkers();
    for (const job of jobsToRun) {
      void runOnMainThread(job);
    }
  };

  const acquireWorker = (): ManagedWorker | null => {
    if (workerUnavailable) return null;
    const existing = idleWorkers.pop();
    if (existing) return existing;
    try {
      const entry: ManagedWorker = { worker: workerFactory(), job: null };
      workers.add(entry);
      return entry;
    } catch {
      workerUnavailable = true;
      return null;
    }
  };

  const dispatchToWorker = (entry: ManagedWorker, job: QueuedJob) => {
    const startedAt = nowMs();
    entry.job = job;

    const handleAbort = () => {
      if (entry.job !== job) return;
      entry.job = null;
      job.cleanupAbort();
      terminateWorker(entry);
      job.reject(abortError());
      finishJobSlot();
    };

    if (job.signal) {
      job.signal.addEventListener("abort", handleAbort, { once: true });
      job.cleanupAbort = () => job.signal?.removeEventListener("abort", handleAbort);
    }

    entry.worker.onmessage = (event: MessageEvent<ImageOptimizerWorkerResponse>) => {
      if (entry.job !== job) return;
      const data = event.data;
      if (!data || data.id !== job.id) return;

      entry.job = null;
      job.cleanupAbort();

      if (data.unsupported) {
        fallbackAllToMainThread(entry, job);
        return;
      }

      idleWorkers.push(entry);
      const elapsedMs = Math.max(0, nowMs() - startedAt);
      if (data.optimized) {
        const optimizedFile = new File([data.buffer], toJpegFileName(job.file.name), {
          type: "image/jpeg",
          lastModified: job.file.lastModified,
        });
        job.resolve({
          file: optimizedFile,
          optimized: true,
          originalBytes: job.file.size,
          outputBytes: optimizedFile.size,
          durationMs: elapsedMs,
          width: data.width,
          height: data.height,
        });
      } else {
        job.resolve({
          file: job.file,
          optimized: false,
          originalBytes: job.file.size,
          outputBytes: job.file.size,
          durationMs: elapsedMs,
          width: data.width,
          height: data.height,
        });
      }
      finishJobSlot();
    };

    entry.worker.onerror = () => {
      if (entry.job !== job) return;
      entry.job = null;
      job.cleanupAbort();
      fallbackAllToMainThread(entry, job);
    };

    try {
      entry.worker.postMessage({
        id: job.id,
        file: job.file,
        maxEdgePx: job.options.maxEdgePx,
        quality: job.options.quality,
        skipBelowBytes: job.options.skipBelowBytes,
        minSavingsRatio: job.options.minSavingsRatio,
      });
    } catch {
      entry.job = null;
      job.cleanupAbort();
      fallbackAllToMainThread(entry, job);
    }
  };

  const drain = () => {
    while (activeCount < maxConcurrency && queue.length > 0) {
      const job = queue.shift()!;
      if (job.signal?.aborted) {
        job.cleanupAbort();
        job.reject(abortError());
        continue;
      }
      clearIdleTimer();
      activeCount++;
      const entry = acquireWorker();
      if (!entry) {
        void runOnMainThread(job);
      } else {
        dispatchToWorker(entry, job);
      }
    }
  };

  const optimize = (
    file: File,
    options?: ImageOptimizeOptions,
    signal?: AbortSignal,
  ): Promise<OptimizedReceiptImage> => {
    if (signal?.aborted) {
      return Promise.reject(abortError());
    }
    if (!OPTIMIZABLE_MIME_TYPES.has(file.type)) {
      return Promise.resolve({
        file,
        optimized: false,
        originalBytes: file.size,
        outputBytes: file.size,
        durationMs: 0,
      });
    }

    const normalized = normalizeOptions(options);
    return new Promise<OptimizedReceiptImage>((resolve, reject) => {
      const job: QueuedJob = {
        id: nextJobId++,
        file,
        options: normalized,
        signal,
        resolve,
        reject,
        cleanupAbort: () => {},
      };

      if (signal) {
        const onQueuedAbort = () => {
          const idx = queue.indexOf(job);
          if (idx >= 0) {
            queue.splice(idx, 1);
            job.cleanupAbort();
            job.reject(abortError());
          }
        };
        signal.addEventListener("abort", onQueuedAbort, { once: true });
        job.cleanupAbort = () => signal.removeEventListener("abort", onQueuedAbort);
      }

      queue.push(job);
      drain();
    });
  };

  const cancelAll = () => {
    clearIdleTimer();
    const pendingQueued = queue.splice(0, queue.length);
    for (const job of pendingQueued) {
      job.cleanupAbort();
      job.reject(abortError());
    }
    for (const entry of Array.from(workers)) {
      const inFlight = entry.job;
      entry.job = null;
      terminateWorker(entry);
      if (inFlight) {
        inFlight.cleanupAbort();
        inFlight.reject(abortError());
        activeCount = Math.max(0, activeCount - 1);
      }
    }
  };

  return {
    optimize,
    cancelAll,
    dispose: cancelAll,
    activeWorkerCount: () => workers.size,
  };
}
