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
  deviceId?: string | null;
  trusted?: boolean;
  rolledOver?: boolean;
};

export type WebSession = Omit<TokenSet, "familyId" | "rolledOver"> & {
  familyId: string | null;
  deviceId?: string | null;
  trusted?: boolean;
  userId: string;
  tokenVersion: number;
  pendingRotationId: string | null;
  createdAt: number;
  lastSeenAt: number;
};

export type ReauthGrant = {
  grantId: string;
  proofToken: string;
  action: string;
  target: string;
  expiresAt: number;
};
