import "server-only";

import type { TokenSet, WebSession } from "./auth-types";
import { createSessionId, isValidSessionId } from "./cookie";
import type { SessionStore } from "./session-store";

type Clock = { now(): number };

const systemClock: Clock = { now: () => Date.now() };

export class SessionService {
  constructor(
    private readonly sessions: SessionStore,
    private readonly clock: Clock = systemClock,
  ) {}

  async create(userId: string, tokens: TokenSet): Promise<{ sessionId: string; session: WebSession }> {
    const now = this.clock.now();
    const session: WebSession = {
      userId,
      ...tokens,
      tokenVersion: 0,
      createdAt: now,
      lastSeenAt: now,
    };

    const sessionId = createSessionId();
    await this.sessions.create(sessionId, session);
    return { sessionId, session: { ...session } };
  }

  async read(sessionId: string | null | undefined): Promise<WebSession | null> {
    if (!isValidSessionId(sessionId)) return null;
    return this.sessions.get(sessionId);
  }

  async touch(sessionId: string): Promise<void> {
    if (isValidSessionId(sessionId)) await this.sessions.touch(sessionId);
  }

  async delete(sessionId: string | null | undefined): Promise<void> {
    if (isValidSessionId(sessionId)) await this.sessions.delete(sessionId);
  }
}
