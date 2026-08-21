import "server-only";

import { createSessionId } from "./cookie";
import type { TokenSet, WebSession } from "./auth-types";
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
    const session: WebSession = {
      userId,
      ...tokens,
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
}

let defaultService: Promise<SessionService> | undefined;
const getDefault = () => (defaultService ??= getSessionStore().then((store) => new SessionService(store)));
export const sessionService = {
  create: async (userId: string, tokens: TokenSet) => (await getDefault()).create(userId, tokens),
  read: async (sessionId: string) => (await getDefault()).read(sessionId),
  touch: async (sessionId: string) => (await getDefault()).touch(sessionId),
  delete: async (sessionId: string) => (await getDefault()).delete(sessionId),
};
