import type { TokenSet, WebSession } from "./auth-types";

export type TokenReplacementResult = "updated" | "version-conflict" | "missing";

export interface SessionStore {
  create(sessionId: string, session: WebSession): Promise<void>;
  get(sessionId: string): Promise<WebSession | null>;
  replaceTokens(
    sessionId: string,
    expectedVersion: number,
    tokens: TokenSet,
  ): Promise<TokenReplacementResult>;
  touch(sessionId: string): Promise<void>;
  delete(sessionId: string): Promise<void>;
}

export interface RefreshLockStore {
  acquire(sessionId: string, owner: string, leaseMs: number): Promise<boolean>;
  extend(sessionId: string, owner: string, leaseMs: number): Promise<boolean>;
  release(sessionId: string, owner: string): Promise<boolean>;
}
