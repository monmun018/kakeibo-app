import "server-only";
import { readBoundedBody, MULTIPART_BODY_LIMIT } from "./body-limits";
import { privateJson } from "../auth/shared";

const thumbnailEdge = 192;
const maxConcurrentThumbnails = 4;
let activeThumbnails = 0;
const supportedTypes = new Set(["image/jpeg", "image/png", "image/webp"]);

export async function receiptThumbnail(upstream: Response): Promise<Response> {
  if (!supportedTypes.has(upstream.headers.get("content-type")?.split(";")[0] ?? "")) {
    await upstream.body?.cancel();
    return privateJson({ error: "not_found" }, 404);
  }
  if (activeThumbnails >= maxConcurrentThumbnails) {
    await upstream.body?.cancel();
    return privateJson({ error: "service_unavailable" }, 503);
  }
  activeThumbnails++;
  try {
    const source = await readBoundedBody(upstream, MULTIPART_BODY_LIMIT);
    if (!source.ok) return privateJson({ error: "not_found" }, 404);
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
  } finally {
    activeThumbnails--;
  }
}
