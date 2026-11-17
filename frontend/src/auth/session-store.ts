import "server-only";

import type { ReauthGrant, TokenSet, WebSession } from "./auth-types";

export type PrepareRotationResult =
  | { status: "prepared"; rotationRequestId: string }
  | { status: "version-conflict" }
  | { status: "missing" };

export type RotationExpectation = {
  expectedFamilyId: string | null;
  expectedVersion: number;
  pendingRotationId: string;
};

export type CompleteRotationResult =
  | "updated"
  | "family-conflict"
  | "version-conflict"
  | "pending-conflict"
  | "missing";

export interface SessionStore {
  create(sessionId: string, session: WebSession): Promise<void>;
  get(sessionId: string): Promise<WebSession | null>;
  replaceTokens(
    sessionId: string,
    expectedVersion: number,
    tokens: TokenSet,
  ): Promise<"updated" | "version-conflict" | "missing">;
  prepareRotation(
    sessionId: string,
    expectedVersion: number,
    proposedId: string,
  ): Promise<PrepareRotationResult>;
  completeRotation(
    sessionId: string,
    expectation: RotationExpectation,
    tokens: TokenSet,
  ): Promise<CompleteRotationResult>;
  touch(sessionId: string): Promise<void>;
  delete(sessionId: string): Promise<void>;
  storeReauthGrant?(sessionId: string, grant: ReauthGrant): Promise<void>;
  consumeReauthGrant?(sessionId: string, grantId: string): Promise<ReauthGrant | null>;
}

export interface RefreshLockStore {
  acquire(sessionId: string, owner: string, leaseMs: number): Promise<boolean>;
  extend(sessionId: string, owner: string, leaseMs: number): Promise<boolean>;
  release(sessionId: string, owner: string): Promise<boolean>;
}
