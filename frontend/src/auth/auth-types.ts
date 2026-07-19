import "server-only";

export type TokenSet = {
  accessToken: string;
  refreshToken: string;
  accessTokenExpiresAt: number;
  refreshTokenExpiresAt: number;
  familyId: string;
  refreshTokenGeneration: number;
  idleExpiresAt: number;
  absoluteExpiresAt: number;
  tokenType: "Bearer";
};

export type WebSession = Omit<TokenSet, "familyId"> & {
  familyId: string | null;
  userId: string;
  tokenVersion: number;
  pendingRotationId: string | null;
  createdAt: number;
  lastSeenAt: number;
};
