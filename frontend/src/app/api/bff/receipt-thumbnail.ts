import "server-only";
import { readBoundedBody, MULTIPART_BODY_LIMIT } from "./body-limits";
import { privateJson } from "../auth/shared";

const thumbnailEdge = 192;
const maxConcurrentThumbnails = 4;
const maxWaitingThumbnails = 48;
const maxThumbnailWaitMs = 10000;
let activeThumbnails = 0;
const waitingThumbnails: Array<() => void> = [];

function acquireThumbnailSlot(signal: AbortSignal): Promise<boolean> {
  if (signal.aborted) return Promise.resolve(false);
  if (activeThumbnails < maxConcurrentThumbnails) {
    activeThumbnails++;
    return Promise.resolve(true);
  }
  if (waitingThumbnails.length >= maxWaitingThumbnails) return Promise.resolve(false);

  return new Promise((resolve) => {
    const admit = () => finish(true);
    const stop = () => finish(false);
    const timer = setTimeout(stop, maxThumbnailWaitMs);
    const finish = (admitted: boolean) => {
      clearTimeout(timer);
      signal.removeEventListener("abort", stop);
      if (!admitted) {
        const position = waitingThumbnails.indexOf(admit);
        if (position >= 0) waitingThumbnails.splice(position, 1);
      }
      resolve(admitted);
    };
    waitingThumbnails.push(admit);
    signal.addEventListener("abort", stop, { once: true });
  });
}

/** Limits upstream preview reads and transforms together, without holding streams in the queue. */
export async function withReceiptThumbnailSlot(
  signal: AbortSignal,
  work: () => Promise<Response>,
): Promise<Response> {
  if (!(await acquireThumbnailSlot(signal))) {
    return privateJson({ error: "service_unavailable" }, 503);
  }
  try {
    if (signal.aborted) return privateJson({ error: "service_unavailable" }, 503);
    return await work();
  } finally {
    const next = waitingThumbnails.shift();
    if (next) next();
    else activeThumbnails--;
  }
}
const supportedTypes = new Set(["image/jpeg", "image/png", "image/webp"]);

export async function receiptThumbnail(upstream: Response): Promise<Response> {
  if (!supportedTypes.has(upstream.headers.get("content-type")?.split(";")[0] ?? "")) {
    await upstream.body?.cancel();
    return privateJson({ error: "not_found" }, 404);
  }
  try {
    const source = await readBoundedBody(upstream, MULTIPART_BODY_LIMIT);
    if (!source.ok) {
      if (upstream.body && !upstream.bodyUsed) await upstream.body.cancel();
      return privateJson({ error: "not_found" }, 404);
    }
    const { default: sharp } = await import("sharp");
    const thumbnail = await sharp(Buffer.from(source.body), { limitInputPixels: 50_000_000 })
      .autoOrient()
      .resize(thumbnailEdge, thumbnailEdge, { fit: "inside", withoutEnlargement: true })
      .webp({ quality: 72 })
      .toBuffer();
    return new Response(Uint8Array.from(thumbnail), {
      headers: { "Content-Type": "image/webp", "Cache-Control": "private, no-store" },
    });
  } catch {
    return privateJson({ error: "not_found" }, 404);
  }
}
