/**
 * Dedicated Web Worker for native receipt image downscaling and EXIF-oriented JPEG encoding.
 * Served statically from `public/workers/` so Next.js Turbopack does not emit raw `.ts` media.
 */
const OPTIMIZABLE_MIME_TYPES = new Set(["image/jpeg", "image/png", "image/webp", "image/heic", "image/heif"]);

function nowMs() {
  return typeof performance !== "undefined" ? performance.now() : Date.now();
}

self.onmessage = async (event) => {
  const { id, file, maxEdgePx, quality, skipBelowBytes, minSavingsRatio } = event.data;
  const startedAt = nowMs();

  if (typeof createImageBitmap !== "function" || typeof OffscreenCanvas !== "function") {
    self.postMessage({ id, unsupported: true });
    return;
  }

  if (!file || !OPTIMIZABLE_MIME_TYPES.has(file.type)) {
    self.postMessage({ id, optimized: false, durationMs: Math.max(0, nowMs() - startedAt) });
    return;
  }

  let bitmap = null;
  try {
    bitmap = await createImageBitmap(file, { imageOrientation: "from-image" });
    const longestEdge = Math.max(bitmap.width, bitmap.height);
    if (longestEdge <= 0) {
      self.postMessage({ id, optimized: false, durationMs: Math.max(0, nowMs() - startedAt) });
      return;
    }

    const scale = Math.min(1, maxEdgePx / longestEdge);
    if (scale >= 1 && file.size <= skipBelowBytes && file.type === "image/jpeg") {
      self.postMessage({
        id,
        optimized: false,
        width: bitmap.width,
        height: bitmap.height,
        durationMs: Math.max(0, nowMs() - startedAt),
      });
      return;
    }

    const targetWidth = Math.max(1, Math.round(bitmap.width * scale));
    const targetHeight = Math.max(1, Math.round(bitmap.height * scale));
    const canvas = new OffscreenCanvas(targetWidth, targetHeight);
    const ctx = canvas.getContext("2d");
    if (!ctx) {
      self.postMessage({ id, unsupported: true });
      return;
    }
    ctx.fillStyle = "#ffffff";
    ctx.fillRect(0, 0, targetWidth, targetHeight);
    ctx.drawImage(bitmap, 0, 0, targetWidth, targetHeight);

    const blob = await canvas.convertToBlob({ type: "image/jpeg", quality });
    if (!blob || blob.size === 0 || blob.size >= Math.floor(file.size * minSavingsRatio)) {
      self.postMessage({
        id,
        optimized: false,
        width: bitmap.width,
        height: bitmap.height,
        durationMs: Math.max(0, nowMs() - startedAt),
      });
      return;
    }

    const buffer = await blob.arrayBuffer();
    self.postMessage(
      {
        id,
        optimized: true,
        buffer,
        width: targetWidth,
        height: targetHeight,
        durationMs: Math.max(0, nowMs() - startedAt),
      },
      [buffer],
    );
  } catch {
    self.postMessage({ id, optimized: false, durationMs: Math.max(0, nowMs() - startedAt) });
  } finally {
    bitmap?.close();
  }
};
