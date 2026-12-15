import type { QueryClient, QueryKey } from "@tanstack/react-query";
import type { RealtimeRecoveryReason, RealtimeSignalEnvelope } from "./model";

export type RealtimeToastVariant = "success" | "info" | "error";

export type RealtimeAdapterContext = {
  queryClient: QueryClient | null;
  translate?: (key: string) => string;
  notify?: (message: string, variant?: RealtimeToastVariant) => void;
  invalidateQuery: (queryKey: QueryKey) => void;
};

/**
 * Contract implemented by feature plugins integrated into the shared SSE infrastructure.
 *
 * - Option 1 (Pure Thin Signal): Declare `eventTypes` and `getInvalidateQueryKeys` to perform
 *   coalesced, single-flight TanStack Query invalidation.
 * - Option 2 (Thin Signal + UI Reaction): Add `onSignal` to run isolated synchronous cache
 *   patches, screen listeners, or user toasts alongside invalidation.
 */
export interface RealtimeFeatureAdapter {
  /** Unique feature adapter identifier (for example "notifications" or "receipts"). */
  id: string;
  /** SSE event types handled by this adapter. */
  eventTypes: readonly string[];
  /** Accepted schemaVersion values; signals outside this set are safely ignored. */
  supportedSchemaVersions?: readonly number[];
  /** Query keys invalidated (with coalescing + single-flight) whenever a matching signal arrives. */
  getInvalidateQueryKeys?: (signal: RealtimeSignalEnvelope) => readonly QueryKey[];
  /** Query keys invalidated on stream recovery triggers (connect, reconnect, stream.reset, visibility). */
  getRecoveryQueryKeys?: (reason: RealtimeRecoveryReason) => readonly QueryKey[];
  /** Optional isolated side-effect hook for local UI reactions and optimistic cache updates. */
  onSignal?: (signal: RealtimeSignalEnvelope, context: RealtimeAdapterContext) => void;
}

/**
 * Dispatches validated SSE signals and lifecycle recovery events across registered feature adapters
 * with per-adapter error and schema-version isolation.
 */
export class RealtimeAdapterRegistry {
  private readonly adapters: RealtimeFeatureAdapter[];
  private readonly byEventType = new Map<string, RealtimeFeatureAdapter[]>();

  constructor(adapters: readonly RealtimeFeatureAdapter[]) {
    this.adapters = [...adapters];
    for (const adapter of adapters) {
      for (const eventType of adapter.eventTypes) {
        const list = this.byEventType.get(eventType) ?? [];
        list.push(adapter);
        this.byEventType.set(eventType, list);
      }
    }
  }

  getRegisteredEventTypes(): string[] {
    return Array.from(this.byEventType.keys());
  }

  dispatchSignal(signal: RealtimeSignalEnvelope, context: RealtimeAdapterContext): void {
    const handlers = this.byEventType.get(signal.type);
    if (!handlers || handlers.length === 0) {
      return;
    }

    for (const adapter of handlers) {
      if (
        adapter.supportedSchemaVersions &&
        !adapter.supportedSchemaVersions.includes(signal.schemaVersion)
      ) {
        continue;
      }

      if (adapter.getInvalidateQueryKeys) {
        try {
          const keys = adapter.getInvalidateQueryKeys(signal);
          for (const key of keys) {
            context.invalidateQuery(key);
          }
        } catch (err) {
          console.error(`Realtime adapter '${adapter.id}' getInvalidateQueryKeys failed:`, err);
        }
      }

      if (adapter.onSignal) {
        try {
          adapter.onSignal(signal, context);
        } catch (err) {
          console.error(`Realtime adapter '${adapter.id}' onSignal failed:`, err);
        }
      }
    }
  }

  dispatchRecovery(reason: RealtimeRecoveryReason, context: RealtimeAdapterContext): void {
    for (const adapter of this.adapters) {
      if (!adapter.getRecoveryQueryKeys) {
        continue;
      }
      try {
        const keys = adapter.getRecoveryQueryKeys(reason);
        for (const key of keys) {
          context.invalidateQuery(key);
        }
      } catch (err) {
        console.error(`Realtime adapter '${adapter.id}' getRecoveryQueryKeys failed:`, err);
      }
    }
  }
}
