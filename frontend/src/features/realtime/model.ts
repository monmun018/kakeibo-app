import { z } from "zod";

export const realtimeSignalSchema = z
  .object({
    type: z.string().min(1),
    schemaVersion: z.number().int().positive().default(1),
    occurredAt: z.string().min(1),
    resourceId: z.string().nullable().optional(),
    eventId: z.string().nullable().optional(),
    payload: z.record(z.string(), z.unknown()).optional(),
    receiptId: z.string().nullable().optional(),
    aggregateVersion: z.number().int().nonnegative().optional(),
  })
  .passthrough();

export type RealtimeSignalEnvelope = z.infer<typeof realtimeSignalSchema>;

export type RealtimeConnectionStatus =
  | "idle"
  | "connecting"
  | "connected"
  | "reconnecting"
  | "exhausted";

export type RealtimeRecoveryReason = "connect" | "reconnect" | "stream.reset" | "visibility";

export type RealtimeRuntimeConfig = {
  coalesceWindowMs: number;
  healthyFallbackPollMs: number;
  degradedPollMs: number;
};

export const DEFAULT_COALESCE_WINDOW_MS = 100;
export const DEFAULT_HEALTHY_FALLBACK_POLL_MS = 300_000;
export const DEFAULT_DEGRADED_POLL_MS = 60_000;

function parseClampedInt(raw: string | null | undefined, min: number, max: number): number | null {
  if (raw === undefined || raw === null || raw.trim() === "") {
    return null;
  }
  const parsed = Number(raw);
  if (!Number.isFinite(parsed)) {
    return null;
  }
  return Math.max(min, Math.min(max, Math.round(parsed)));
}

/**
 * Resolves realtime coalescing and fallback polling timing parameters from environment defaults
 * and optional runtime benchmark overrides.
 */
export function resolveRealtimeRuntimeConfig(): RealtimeRuntimeConfig {
  const envCoalesce =
    parseClampedInt(process.env.NEXT_PUBLIC_REALTIME_COALESCE_MS, 0, 2000) ??
    DEFAULT_COALESCE_WINDOW_MS;
  const envHealthyPoll =
    parseClampedInt(process.env.NEXT_PUBLIC_REALTIME_HEALTHY_POLL_MS, 5_000, 600_000) ??
    DEFAULT_HEALTHY_FALLBACK_POLL_MS;
  const envDegradedPoll =
    parseClampedInt(process.env.NEXT_PUBLIC_REALTIME_DEGRADED_POLL_MS, 5_000, 300_000) ??
    DEFAULT_DEGRADED_POLL_MS;

  if (typeof window === "undefined") {
    return {
      coalesceWindowMs: envCoalesce,
      healthyFallbackPollMs: envHealthyPoll,
      degradedPollMs: envDegradedPoll,
    };
  }

  const winOverride = (window as unknown as {
    __KAKEIBO_REALTIME_CONFIG__?: Partial<RealtimeRuntimeConfig>;
  }).__KAKEIBO_REALTIME_CONFIG__;
  const search = new URLSearchParams(window.location.search);
  let storedCoalesce: string | null = null;
  let storedHealthyPoll: string | null = null;
  try {
    storedCoalesce = window.localStorage.getItem("kakeibo.realtime.coalesceMs");
    storedHealthyPoll = window.localStorage.getItem("kakeibo.realtime.healthyPollMs");
  } catch {
    // Ignore storage access errors in restricted frames
  }

  const coalesceWindowMs =
    (typeof winOverride?.coalesceWindowMs === "number"
      ? parseClampedInt(String(winOverride.coalesceWindowMs), 0, 2000)
      : null) ??
    parseClampedInt(search.get("rtCoalesceMs"), 0, 2000) ??
    parseClampedInt(storedCoalesce, 0, 2000) ??
    envCoalesce;

  const healthyFallbackPollMs =
    (typeof winOverride?.healthyFallbackPollMs === "number"
      ? parseClampedInt(String(winOverride.healthyFallbackPollMs), 5_000, 600_000)
      : null) ??
    parseClampedInt(search.get("rtHealthyPollMs"), 5_000, 600_000) ??
    parseClampedInt(storedHealthyPoll, 5_000, 600_000) ??
    envHealthyPoll;

  const degradedPollMs =
    (typeof winOverride?.degradedPollMs === "number"
      ? parseClampedInt(String(winOverride.degradedPollMs), 5_000, 300_000)
      : null) ?? envDegradedPoll;

  return {
    coalesceWindowMs,
    healthyFallbackPollMs,
    degradedPollMs,
  };
}

/**
 * Safely parses and validates an incoming SSE JSON payload into a {@link RealtimeSignalEnvelope},
 * returning {@code null} for heartbeats or malformed frames so other adapters remain unaffected.
 */
export function parseRealtimeSignal(raw: string): RealtimeSignalEnvelope | null {
  try {
    const parsed = JSON.parse(raw);
    const result = realtimeSignalSchema.safeParse(parsed);
    return result.success ? result.data : null;
  } catch {
    return null;
  }
}
