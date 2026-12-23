import { afterEach, describe, expect, it, vi } from "vitest";
import { optimizeReceiptImage } from "../features/receipts/image-optimizer";

describe("optimizeReceiptImage", () => {
  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it("passes PDFs through unchanged without invoking image decode", async () => {
    const createBitmap = vi.fn();
    vi.stubGlobal("createImageBitmap", createBitmap);
    const pdf = new File([new Uint8Array(500_000)], "receipt.pdf", { type: "application/pdf" });

    const result = await optimizeReceiptImage(pdf);

    expect(result.optimized).toBe(false);
    expect(result.file).toBe(pdf);
    expect(createBitmap).not.toHaveBeenCalled();
  });

  it("passes small JPEGs already within maxEdgePx through unchanged and closes bitmap", async () => {
    const close = vi.fn();
    vi.stubGlobal("createImageBitmap", vi.fn().mockResolvedValue({ width: 1200, height: 1800, close }));
    vi.stubGlobal(
      "OffscreenCanvas",
      class MockCanvas {
        getContext() {
          return { fillStyle: "", fillRect: vi.fn(), drawImage: vi.fn() };
        }
        convertToBlob() {
          return Promise.resolve(new Blob([new Uint8Array(50_000)], { type: "image/jpeg" }));
        }
      },
    );

    const small = new File([new Uint8Array(250_000)], "small.jpg", { type: "image/jpeg" });
    const result = await optimizeReceiptImage(small, { maxEdgePx: 2048, skipBelowBytes: 400_000 });

    expect(result.optimized).toBe(false);
    expect(result.file).toBe(small);
    expect(close).toHaveBeenCalledTimes(1);
  });

  it("downscales oversized images with EXIF orientation and renames extension to .jpg", async () => {
    const close = vi.fn();
    const drawImage = vi.fn();
    const createImageBitmap = vi.fn().mockResolvedValue({ width: 3024, height: 4032, close });
    let encodedWidth = 0;
    let encodedHeight = 0;
    vi.stubGlobal("createImageBitmap", createImageBitmap);
    vi.stubGlobal(
      "OffscreenCanvas",
      class MockCanvas {
        constructor(width: number, height: number) {
          encodedWidth = width;
          encodedHeight = height;
        }
        getContext() {
          return { fillStyle: "", fillRect: vi.fn(), drawImage };
        }
        convertToBlob() {
          return Promise.resolve(new Blob([new Uint8Array(350_000)], { type: "image/jpeg" }));
        }
      },
    );

    const big = new File([new Uint8Array(3_000_000)], "camera.png", { type: "image/png" });
    const result = await optimizeReceiptImage(big, { maxEdgePx: 2048, quality: 0.85 });

    expect(createImageBitmap).toHaveBeenCalledWith(big, { imageOrientation: "from-image" });
    expect(encodedWidth).toBe(1536);
    expect(encodedHeight).toBe(2048);
    expect(result.optimized).toBe(true);
    expect(result.file.type).toBe("image/jpeg");
    expect(result.file.name).toBe("camera.jpg");
    expect(result.outputBytes).toBe(350_000);
    expect(result.originalBytes).toBe(3_000_000);
    expect(close).toHaveBeenCalledTimes(1);
  });

  it("falls back to original file when re-encoded output does not save enough bytes", async () => {
    const close = vi.fn();
    vi.stubGlobal("createImageBitmap", vi.fn().mockResolvedValue({ width: 2400, height: 3200, close }));
    vi.stubGlobal(
      "OffscreenCanvas",
      class MockCanvas {
        getContext() {
          return { fillStyle: "", fillRect: vi.fn(), drawImage: vi.fn() };
        }
        convertToBlob() {
          return Promise.resolve(new Blob([new Uint8Array(990_000)], { type: "image/jpeg" }));
        }
      },
    );

    const original = new File([new Uint8Array(1_000_000)], "photo.jpg", { type: "image/jpeg" });
    const result = await optimizeReceiptImage(original, { maxEdgePx: 2048 });

    expect(result.optimized).toBe(false);
    expect(result.file).toBe(original);
    expect(close).toHaveBeenCalledTimes(1);
  });

  it("falls back cleanly when browser cannot decode image (e.g., HEIC)", async () => {
    vi.stubGlobal("createImageBitmap", vi.fn().mockRejectedValue(new Error("decode error")));
    vi.stubGlobal(
      "OffscreenCanvas",
      class MockCanvas {
        getContext() {
          return null;
        }
      },
    );

    const heic = new File([new Uint8Array(2_000_000)], "photo.heic", { type: "image/heic" });
    const result = await optimizeReceiptImage(heic);

    expect(result.optimized).toBe(false);
    expect(result.file).toBe(heic);
  });
});
