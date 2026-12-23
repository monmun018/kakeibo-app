export type ImageOptimizeOptions = {
  maxEdgePx?: number;
  quality?: number;
  skipBelowBytes?: number;
  minSavingsRatio?: number;
};

export type OptimizedReceiptImage = {
  file: File;
  optimized: boolean;
  originalBytes: number;
  outputBytes: number;
  durationMs: number;
  width?: number;
  height?: number;
};

export const DEFAULT_MAX_EDGE_PX = 2048;
export const DEFAULT_JPEG_QUALITY = 0.85;
export const DEFAULT_SKIP_BELOW_BYTES = 400_000;
export const DEFAULT_MIN_SAVINGS_RATIO = 0.95;

export const OPTIMIZABLE_MIME_TYPES = new Set([
  "image/jpeg",
  "image/png",
  "image/webp",
  "image/heic",
  "image/heif",
]);

export function toJpegFileName(name: string): string {
  const dot = name.lastIndexOf(".");
  const base = dot > 0 ? name.slice(0, dot) : name;
  return `${base}.jpg`;
}

function canUseCanvasEncoding(): boolean {
  return (
    typeof createImageBitmap === "function" &&
    (typeof OffscreenCanvas === "function" || typeof document !== "undefined")
  );
}

async function encodeCanvasToJpeg(
  source: ImageBitmap,
  targetWidth: number,
  targetHeight: number,
  quality: number,
): Promise<Blob | null> {
  if (typeof OffscreenCanvas === "function") {
    const canvas = new OffscreenCanvas(targetWidth, targetHeight);
    const ctx = canvas.getContext("2d");
    if (!ctx) return null;
    ctx.fillStyle = "#ffffff";
    ctx.fillRect(0, 0, targetWidth, targetHeight);
    ctx.drawImage(source, 0, 0, targetWidth, targetHeight);
    return canvas.convertToBlob({ type: "image/jpeg", quality });
  }

  const canvas = document.createElement("canvas");
  canvas.width = targetWidth;
  canvas.height = targetHeight;
  const ctx = canvas.getContext("2d");
  if (!ctx) return null;
  ctx.fillStyle = "#ffffff";
  ctx.fillRect(0, 0, targetWidth, targetHeight);
  ctx.drawImage(source, 0, 0, targetWidth, targetHeight);
  return new Promise<Blob | null>((resolve) => {
    canvas.toBlob((blob) => resolve(blob), "image/jpeg", quality);
  });
}

/**
 * Downscales and re-encodes oversized receipt photos to EXIF-oriented RGB JPEG before upload.
 * Always falls back cleanly to the original File when:
 * - the MIME type is non-raster (e.g., PDF) or unsupported,
 * - the image is already small and within `maxEdgePx`,
 * - browser image decode/canvas APIs are unavailable or fail (e.g., HEIC on non-Safari), or
 * - the re-encoded output does not save at least 5% over the original file size.
 */
export async function optimizeReceiptImage(
  file: File,
  options: ImageOptimizeOptions = {},
): Promise<OptimizedReceiptImage> {
  const startedAt = typeof performance !== "undefined" ? performance.now() : Date.now();
  const maxEdgePx = options.maxEdgePx ?? DEFAULT_MAX_EDGE_PX;
  const quality = options.quality ?? DEFAULT_JPEG_QUALITY;
  const skipBelowBytes = options.skipBelowBytes ?? DEFAULT_SKIP_BELOW_BYTES;
  const minSavingsRatio = options.minSavingsRatio ?? DEFAULT_MIN_SAVINGS_RATIO;

  const finish = (
    outFile: File,
    optimized: boolean,
    dims?: { width?: number; height?: number },
  ): OptimizedReceiptImage => {
    const now = typeof performance !== "undefined" ? performance.now() : Date.now();
    return {
      file: outFile,
      optimized,
      originalBytes: file.size,
      outputBytes: outFile.size,
      durationMs: Math.max(0, now - startedAt),
      width: dims?.width,
      height: dims?.height,
    };
  };

  if (!OPTIMIZABLE_MIME_TYPES.has(file.type) || !canUseCanvasEncoding()) {
    return finish(file, false);
  }

  let bitmap: ImageBitmap | null = null;
  try {
    bitmap = await createImageBitmap(file, { imageOrientation: "from-image" });
    const longestEdge = Math.max(bitmap.width, bitmap.height);
    if (longestEdge <= 0) {
      return finish(file, false);
    }

    const scale = Math.min(1, maxEdgePx / longestEdge);
    if (scale >= 1 && file.size <= skipBelowBytes && file.type === "image/jpeg") {
      return finish(file, false, { width: bitmap.width, height: bitmap.height });
    }

    const targetWidth = Math.max(1, Math.round(bitmap.width * scale));
    const targetHeight = Math.max(1, Math.round(bitmap.height * scale));
    const blob = await encodeCanvasToJpeg(bitmap, targetWidth, targetHeight, quality);

    if (!blob || blob.size === 0 || blob.size >= Math.floor(file.size * minSavingsRatio)) {
      return finish(file, false, { width: bitmap.width, height: bitmap.height });
    }

    const optimizedFile = new File([blob], toJpegFileName(file.name), {
      type: "image/jpeg",
      lastModified: file.lastModified,
    });
    return finish(optimizedFile, true, { width: targetWidth, height: targetHeight });
  } catch {
    return finish(file, false);
  } finally {
    bitmap?.close();
  }
}
