import { afterEach, describe, expect, it, vi } from "vitest";
import {
  createReceiptImageOptimizerPool,
  type ImageOptimizerWorkerRequest,
  type ImageOptimizerWorkerResponse,
  type WorkerLike,
} from "../features/receipts/image-optimizer-pool";

class FakeWorker implements WorkerLike {
  onmessage: ((event: MessageEvent<ImageOptimizerWorkerResponse>) => void) | null = null;
  onerror: ((event: ErrorEvent) => void) | null = null;
  terminated = false;
  lastRequest: ImageOptimizerWorkerRequest | null = null;
  onPost?: (req: ImageOptimizerWorkerRequest, worker: FakeWorker) => void;

  postMessage(message: ImageOptimizerWorkerRequest): void {
    this.lastRequest = message;
    this.onPost?.(message, this);
  }

  emitMessage(data: ImageOptimizerWorkerResponse): void {
    this.onmessage?.({ data } as MessageEvent<ImageOptimizerWorkerResponse>);
  }

  emitError(): void {
    this.onerror?.(new ErrorEvent("error", { message: "worker crash" }));
  }

  terminate(): void {
    this.terminated = true;
  }
}

describe("createReceiptImageOptimizerPool", () => {
  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it("caps active worker concurrency at 2 across 5 queued images and wraps JPEG output", async () => {
    let active = 0;
    let peak = 0;
    const workers: FakeWorker[] = [];

    const pool = createReceiptImageOptimizerPool({
      concurrency: 2,
      idleTimeoutMs: 0,
      workerFactory: () => {
        const w = new FakeWorker();
        w.onPost = (req, target) => {
          active++;
          peak = Math.max(peak, active);
          setTimeout(() => {
            active--;
            target.emitMessage({
              id: req.id,
              optimized: true,
              buffer: new Uint8Array([0xff, 0xd8, 0xff, 0xd9]).buffer,
              width: 1536,
              height: 2048,
              durationMs: 12,
            });
          }, 15);
        };
        workers.push(w);
        return w;
      },
    });

    const files = [1, 2, 3, 4, 5].map(
      (i) => new File([new Uint8Array(600_000)], `photo-${i}.png`, { type: "image/png", lastModified: 1234 }),
    );
    const results = await Promise.all(files.map((file) => pool.optimize(file)));

    expect(peak).toBe(2);
    expect(workers.length).toBeLessThanOrEqual(2);
    expect(results).toHaveLength(5);
    expect(results[0].optimized).toBe(true);
    expect(results[0].file.type).toBe("image/jpeg");
    expect(results[0].file.name).toBe("photo-1.jpg");
    expect(results[0].file.lastModified).toBe(1234);
    expect(results[0].outputBytes).toBe(4);

    pool.dispose();
    expect(pool.activeWorkerCount()).toBe(0);
    expect(workers.every((w) => w.terminated)).toBe(true);
  });

  it("returns original file unchanged for PDFs without spawning a worker and when worker skips", async () => {
    const workerFactory = vi.fn(() => {
      const w = new FakeWorker();
      w.onPost = (req, target) => {
        target.emitMessage({ id: req.id, optimized: false, width: 1000, height: 1500, durationMs: 4 });
      };
      return w;
    });
    const pool = createReceiptImageOptimizerPool({ workerFactory, idleTimeoutMs: 0 });

    const pdf = new File([new Uint8Array(500_000)], "receipt.pdf", { type: "application/pdf" });
    const pdfResult = await pool.optimize(pdf);
    expect(pdfResult.optimized).toBe(false);
    expect(pdfResult.file).toBe(pdf);
    expect(workerFactory).not.toHaveBeenCalled();

    const smallJpg = new File([new Uint8Array(200_000)], "small.jpg", { type: "image/jpeg" });
    const jpgResult = await pool.optimize(smallJpg);
    expect(jpgResult.optimized).toBe(false);
    expect(jpgResult.file).toBe(smallJpg);
    expect(workerFactory).toHaveBeenCalledTimes(1);

    pool.dispose();
  });

  it("falls back to main-thread optimizeReceiptImage when Worker is unavailable or factory throws", async () => {
    const close = vi.fn();
    vi.stubGlobal("Worker", undefined);
    vi.stubGlobal("createImageBitmap", vi.fn().mockResolvedValue({ width: 3000, height: 4000, close }));
    vi.stubGlobal(
      "OffscreenCanvas",
      class MockCanvas {
        getContext() {
          return { fillStyle: "", fillRect: vi.fn(), drawImage: vi.fn() };
        }
        convertToBlob() {
          return Promise.resolve(new Blob([new Uint8Array(300_000)], { type: "image/jpeg" }));
        }
      },
    );

    const noWorkerPool = createReceiptImageOptimizerPool({ idleTimeoutMs: 0 });
    const file = new File([new Uint8Array(2_000_000)], "cam.png", { type: "image/png" });
    const r1 = await noWorkerPool.optimize(file);
    expect(r1.optimized).toBe(true);
    expect(r1.file.name).toBe("cam.jpg");

    const throwingPool = createReceiptImageOptimizerPool({
      idleTimeoutMs: 0,
      workerFactory: () => {
        throw new Error("worker blocked by CSP");
      },
    });
    const r2 = await throwingPool.optimize(file);
    expect(r2.optimized).toBe(true);
    expect(r2.file.type).toBe("image/jpeg");
    expect(close).toHaveBeenCalledTimes(2);
  });

  it("falls back to main thread when worker reports unsupported or emits an error", async () => {
    const close = vi.fn();
    vi.stubGlobal("createImageBitmap", vi.fn().mockResolvedValue({ width: 3000, height: 4000, close }));
    vi.stubGlobal(
      "OffscreenCanvas",
      class MockCanvas {
        getContext() {
          return { fillStyle: "", fillRect: vi.fn(), drawImage: vi.fn() };
        }
        convertToBlob() {
          return Promise.resolve(new Blob([new Uint8Array(250_000)], { type: "image/jpeg" }));
        }
      },
    );

    const unsupportedWorker = new FakeWorker();
    unsupportedWorker.onPost = (req, target) => target.emitMessage({ id: req.id, unsupported: true });
    const unsupportedPool = createReceiptImageOptimizerPool({
      idleTimeoutMs: 0,
      workerFactory: () => unsupportedWorker,
    });
    const file = new File([new Uint8Array(2_000_000)], "receipt.png", { type: "image/png" });
    const r1 = await unsupportedPool.optimize(file);
    expect(unsupportedWorker.terminated).toBe(true);
    expect(r1.optimized).toBe(true);

    const crashingWorker = new FakeWorker();
    crashingWorker.onPost = (_req, target) => target.emitError();
    const crashPool = createReceiptImageOptimizerPool({
      idleTimeoutMs: 0,
      workerFactory: () => crashingWorker,
    });
    const r2 = await crashPool.optimize(file);
    expect(crashingWorker.terminated).toBe(true);
    expect(r2.optimized).toBe(true);
  });

  it("terminates in-flight worker immediately on abort and rejects queued jobs", async () => {
    const workers: FakeWorker[] = [];
    const pool = createReceiptImageOptimizerPool({
      concurrency: 1,
      idleTimeoutMs: 0,
      workerFactory: () => {
        const w = new FakeWorker();
        workers.push(w);
        return w;
      },
    });

    const controller1 = new AbortController();
    const controller2 = new AbortController();
    const file1 = new File([new Uint8Array(1_000_000)], "p1.jpg", { type: "image/jpeg" });
    const file2 = new File([new Uint8Array(1_000_000)], "p2.jpg", { type: "image/jpeg" });

    const p1 = pool.optimize(file1, undefined, controller1.signal);
    const p2 = pool.optimize(file2, undefined, controller2.signal);

    expect(workers).toHaveLength(1);
    controller2.abort();
    await expect(p2).rejects.toMatchObject({ name: "AbortError" });
    expect(workers[0].terminated).toBe(false);

    controller1.abort();
    await expect(p1).rejects.toMatchObject({ name: "AbortError" });
    expect(workers[0].terminated).toBe(true);
    expect(pool.activeWorkerCount()).toBe(0);
  });

  it("terminates all active workers and rejects pending jobs on cancelAll", async () => {
    const workers: FakeWorker[] = [];
    const pool = createReceiptImageOptimizerPool({
      concurrency: 2,
      idleTimeoutMs: 0,
      workerFactory: () => {
        const w = new FakeWorker();
        workers.push(w);
        return w;
      },
    });

    const file = new File([new Uint8Array(1_000_000)], "p.jpg", { type: "image/jpeg" });
    const p1 = pool.optimize(file);
    const p2 = pool.optimize(file);
    const p3 = pool.optimize(file);

    expect(workers).toHaveLength(2);
    pool.cancelAll();

    await expect(p1).rejects.toMatchObject({ name: "AbortError" });
    await expect(p2).rejects.toMatchObject({ name: "AbortError" });
    await expect(p3).rejects.toMatchObject({ name: "AbortError" });
    expect(workers.every((w) => w.terminated)).toBe(true);
    expect(pool.activeWorkerCount()).toBe(0);
  });

  it("settles every in-flight job on main thread when one concurrent worker reports unsupported", async () => {
    const close = vi.fn();
    vi.stubGlobal("createImageBitmap", vi.fn().mockResolvedValue({ width: 3000, height: 4000, close }));
    vi.stubGlobal(
      "OffscreenCanvas",
      class MockCanvas {
        getContext() {
          return { fillStyle: "", fillRect: vi.fn(), drawImage: vi.fn() };
        }
        convertToBlob() {
          return Promise.resolve(new Blob([new Uint8Array(250_000)], { type: "image/jpeg" }));
        }
      },
    );

    const workers: FakeWorker[] = [];
    const posted: Array<{ id: number; worker: FakeWorker }> = [];
    const pool = createReceiptImageOptimizerPool({
      concurrency: 2,
      idleTimeoutMs: 0,
      workerFactory: () => {
        const w = new FakeWorker();
        w.onPost = (req, target) => {
          posted.push({ id: req.id, worker: target });
        };
        workers.push(w);
        return w;
      },
    });

    const f1 = new File([new Uint8Array(2_000_000)], "p1.png", { type: "image/png" });
    const f2 = new File([new Uint8Array(2_000_000)], "p2.png", { type: "image/png" });
    const f3 = new File([new Uint8Array(2_000_000)], "p3.png", { type: "image/png" });

    const p1 = pool.optimize(f1);
    const p2 = pool.optimize(f2);
    expect(workers).toHaveLength(2);
    expect(posted).toHaveLength(2);

    // Worker 1 reports unsupported while Worker 2 is still in-flight.
    posted[0].worker.emitMessage({ id: posted[0].id, unsupported: true });

    const [r1, r2] = await Promise.all([p1, p2]);
    expect(r1.optimized).toBe(true);
    expect(r2.optimized).toBe(true);
    expect(workers.every((w) => w.terminated)).toBe(true);
    expect(pool.activeWorkerCount()).toBe(0);

    // Subsequent jobs go straight to main thread without spawning new workers.
    const r3 = await pool.optimize(f3);
    expect(r3.optimized).toBe(true);
    expect(workers).toHaveLength(2);
  });

  it("settles every in-flight job on main thread when one concurrent worker emits an error", async () => {
    const close = vi.fn();
    vi.stubGlobal("createImageBitmap", vi.fn().mockResolvedValue({ width: 3000, height: 4000, close }));
    vi.stubGlobal(
      "OffscreenCanvas",
      class MockCanvas {
        getContext() {
          return { fillStyle: "", fillRect: vi.fn(), drawImage: vi.fn() };
        }
        convertToBlob() {
          return Promise.resolve(new Blob([new Uint8Array(250_000)], { type: "image/jpeg" }));
        }
      },
    );

    const workers: FakeWorker[] = [];
    const pool = createReceiptImageOptimizerPool({
      concurrency: 2,
      idleTimeoutMs: 0,
      workerFactory: () => {
        const w = new FakeWorker();
        workers.push(w);
        return w;
      },
    });

    const controller2 = new AbortController();
    const f1 = new File([new Uint8Array(2_000_000)], "p1.png", { type: "image/png" });
    const f2 = new File([new Uint8Array(2_000_000)], "p2.png", { type: "image/png" });
    const p1 = pool.optimize(f1);
    const p2 = pool.optimize(f2, undefined, controller2.signal);
    expect(workers).toHaveLength(2);

    workers[0].emitError();

    const [r1, r2] = await Promise.all([p1, p2]);
    expect(r1.optimized).toBe(true);
    expect(r2.optimized).toBe(true);
    expect(workers.every((w) => w.terminated)).toBe(true);
    expect(pool.activeWorkerCount()).toBe(0);

    // Aborting after fallback must not invoke the dead worker's listener.
    expect(() => controller2.abort()).not.toThrow();
  });
});
