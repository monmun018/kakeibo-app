import type { QueryClient, QueryKey } from "@tanstack/react-query";

type PendingKeyState = {
  queryKey: QueryKey;
  timer: ReturnType<typeof setTimeout> | null;
  inFlight: boolean;
  dirty: boolean;
};

/**
 * Coalesces query invalidation requests per normalized query key within a bounded leading-edge
 * window and guarantees single-flight execution with a dirty follow-up refetch when a signal
 * arrives while a matching query request is already in flight.
 */
export class RealtimeQueryInvalidator {
  private readonly queryClient: QueryClient | null;
  private readonly getCoalesceMs: () => number;
  private readonly entries = new Map<string, PendingKeyState>();
  private unsubscribeCache: (() => void) | null = null;
  private disposed = false;

  constructor(queryClient: QueryClient | null, getCoalesceMs: () => number) {
    this.queryClient = queryClient;
    this.getCoalesceMs = getCoalesceMs;

    if (queryClient) {
      this.unsubscribeCache = queryClient.getQueryCache().subscribe(() => {
        if (this.disposed) return;
        this.checkDirtyAfterFetchCompletion();
      });
    }
  }

  schedule(queryKey: QueryKey): void {
    if (this.disposed || !this.queryClient) {
      return;
    }

    const keyId = JSON.stringify(queryKey);
    let entry = this.entries.get(keyId);
    if (!entry) {
      entry = { queryKey, timer: null, inFlight: false, dirty: false };
      this.entries.set(keyId, entry);
    }

    if (this.isKeyFetching(entry)) {
      entry.dirty = true;
      return;
    }

    const coalesceMs = Math.max(0, this.getCoalesceMs());
    if (coalesceMs === 0) {
      if (entry.timer !== null) {
        clearTimeout(entry.timer);
        entry.timer = null;
      }
      void this.executeInvalidate(keyId, entry);
      return;
    }

    // Leading-edge bounded window: keep existing timer under sustained bursts
    if (entry.timer === null) {
      entry.timer = setTimeout(() => {
        entry!.timer = null;
        void this.executeInvalidate(keyId, entry!);
      }, coalesceMs);
    }
  }

  dispose(): void {
    this.disposed = true;
    for (const entry of this.entries.values()) {
      if (entry.timer !== null) {
        clearTimeout(entry.timer);
        entry.timer = null;
      }
    }
    this.entries.clear();
    if (this.unsubscribeCache) {
      this.unsubscribeCache();
      this.unsubscribeCache = null;
    }
  }

  private isKeyFetching(entry: PendingKeyState): boolean {
    if (entry.inFlight) {
      return true;
    }
    return (this.queryClient?.isFetching({ queryKey: entry.queryKey }) ?? 0) > 0;
  }

  private checkDirtyAfterFetchCompletion(): void {
    for (const [keyId, entry] of this.entries.entries()) {
      if (!entry.dirty || entry.timer !== null) {
        continue;
      }
      if (!this.isKeyFetching(entry)) {
        entry.dirty = false;
        const coalesceMs = Math.max(0, this.getCoalesceMs());
        if (coalesceMs === 0) {
          void this.executeInvalidate(keyId, entry);
        } else {
          entry.timer = setTimeout(() => {
            entry.timer = null;
            void this.executeInvalidate(keyId, entry);
          }, coalesceMs);
        }
      }
    }
  }

  private async executeInvalidate(keyId: string, entry: PendingKeyState): Promise<void> {
    if (this.disposed || !this.queryClient) {
      return;
    }
    if (this.isKeyFetching(entry)) {
      entry.dirty = true;
      return;
    }

    entry.inFlight = true;
    entry.dirty = false;
    try {
      await this.queryClient.invalidateQueries({ queryKey: entry.queryKey });
    } finally {
      entry.inFlight = false;
      if (this.disposed) {
        return;
      }
      const current = this.entries.get(keyId);
      if (current && current.dirty && !this.isKeyFetching(current) && current.timer === null) {
        current.dirty = false;
        const coalesceMs = Math.max(0, this.getCoalesceMs());
        if (coalesceMs === 0) {
          void this.executeInvalidate(keyId, current);
        } else {
          current.timer = setTimeout(() => {
            current.timer = null;
            void this.executeInvalidate(keyId, current);
          }, coalesceMs);
        }
      }
    }
  }
}
