import "server-only";

import { createSessionId } from "./cookie";
import type { ReauthGrant, TokenSet, WebSession } from "./auth-types";
import type { SessionStore } from "./session-store";
import { getSessionStore } from "./redis-session-store";

export class SessionService {
  constructor(
    private readonly store: SessionStore,
    private readonly now: () => number = Date.now,
  ) {}
  async create(userId: string, tokens: TokenSet): Promise<{ sessionId: string; session: WebSession }> {
    const sessionId = createSessionId();
    const timestamp = this.now();
    const { rolledOver: _ignored, ...tokenFields } = tokens;
    void _ignored;
    const session: WebSession = {
      userId,
      ...tokenFields,
      deviceId: tokens.deviceId ?? null,
      trusted: tokens.trusted ?? false,
      tokenVersion: 0,
      pendingRotationId: null,
      createdAt: timestamp,
      lastSeenAt: timestamp,
    };
    await this.store.create(sessionId, session);
    return { sessionId, session };
  }
  read(sessionId: string) {
    return this.store.get(sessionId);
  }
  touch(sessionId: string) {
    return this.store.touch(sessionId);
  }
  delete(sessionId: string) {
    return this.store.delete(sessionId);
  }
  async storeReauthGrant(sessionId: string, grant: ReauthGrant): Promise<void> {
    if (!this.store.storeReauthGrant) {
      throw new Error("Session store does not support reauth grants");
    }
    await this.store.storeReauthGrant(sessionId, grant);
  }
  async consumeReauthGrant(sessionId: string, grantId: string): Promise<ReauthGrant | null> {
    if (!this.store.consumeReauthGrant) {
      throw new Error("Session store does not support reauth grants");
    }
    return this.store.consumeReauthGrant(sessionId, grantId);
  }
}

let defaultService: Promise<SessionService> | undefined;
const getDefault = () => (defaultService ??= getSessionStore().then((store) => new SessionService(store)));
export const sessionService = {
  create: async (userId: string, tokens: TokenSet) => (await getDefault()).create(userId, tokens),
  read: async (sessionId: string) => (await getDefault()).read(sessionId),
  touch: async (sessionId: string) => (await getDefault()).touch(sessionId),
  delete: async (sessionId: string) => (await getDefault()).delete(sessionId),
  storeReauthGrant: async (sessionId: string, grant: ReauthGrant) =>
    (await getDefault()).storeReauthGrant(sessionId, grant),
  consumeReauthGrant: async (sessionId: string, grantId: string) =>
    (await getDefault()).consumeReauthGrant(sessionId, grantId),
};
