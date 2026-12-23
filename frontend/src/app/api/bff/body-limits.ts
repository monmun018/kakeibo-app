import "server-only";

export const JSON_BODY_LIMIT = 1024 * 1024;
export const MULTIPART_BODY_LIMIT = 12 * 1024 * 1024;

export type BodyReadResult =
  | { ok: true; body: ArrayBuffer }
  | { ok: false; reason: "too_large" | "read_error" };

export function validDeclaredBodyLength(request: Pick<Request, "headers">, limit: number): boolean {
  const value = request.headers.get("content-length");
  if (value === null) return true;
  if (!/^\d+$/.test(value)) return false;
  const length = Number(value);
  return Number.isSafeInteger(length) && length <= limit;
}

export class PayloadTooLargeError extends Error {
  constructor(message = "Payload exceeded configured limit") {
    super(message);
    this.name = "PayloadTooLargeError";
  }
}

export type BoundedByteStream = {
  stream: ReadableStream<Uint8Array>;
  getBytesRead: () => number;
  didExceedLimit: () => boolean;
};

/**
 * Wraps an incoming request stream with a strict byte ceiling so uploads can be forwarded
 * without buffering the full payload in Node.js memory.
 */
export function createBoundedByteStream(
  source: ReadableStream<Uint8Array>,
  limit: number,
): BoundedByteStream {
  let bytesRead = 0;
  let exceeded = false;

  const transform = new TransformStream<Uint8Array, Uint8Array>({
    transform(chunk, controller) {
      bytesRead += chunk.byteLength;
      if (bytesRead > limit) {
        exceeded = true;
        controller.error(new PayloadTooLargeError());
        return;
      }
      controller.enqueue(chunk);
    },
  });

  return {
    stream: source.pipeThrough(transform),
    getBytesRead: () => bytesRead,
    didExceedLimit: () => exceeded,
  };
}

export async function readBoundedBody(
  request: Pick<Request, "headers" | "body">,
  limit: number,
): Promise<BodyReadResult> {
  if (!validDeclaredBodyLength(request, limit)) return { ok: false, reason: "too_large" };
  if (!request.body) return { ok: true, body: new ArrayBuffer(0) };

  const reader = request.body.getReader();
  const chunks: Uint8Array[] = [];
  let total = 0;
  try {
    while (true) {
      const { done, value } = await reader.read();
      if (done) break;
      total += value.byteLength;
      if (total > limit) {
        try {
          await reader.cancel();
        } catch {
          /* size rejection still wins */
        }
        return { ok: false, reason: "too_large" };
      }
      chunks.push(value);
    }
  } catch {
    try {
      await reader.cancel();
    } catch {
      /* already errored */
    }
    return { ok: false, reason: "read_error" };
  }

  if (chunks.length === 1) {
    const only = chunks[0];
    if (
      only.buffer instanceof ArrayBuffer &&
      only.byteOffset === 0 &&
      only.byteLength === only.buffer.byteLength
    ) {
      return { ok: true, body: only.buffer };
    }
  }
  const body = new Uint8Array(total);
  let offset = 0;
  for (const chunk of chunks) {
    body.set(chunk, offset);
    offset += chunk.byteLength;
  }
  return { ok: true, body: body.buffer };
}
