import "server-only";

export type TokenSet = {
  accessToken: string;
  refreshToken: string;
  accessTokenExpiresAt: number;
  refreshTokenExpiresAt: number;
  tokenType: "Bearer";
};

export type WebSession = TokenSet & {
  userId: string;
  tokenVersion: number;
  createdAt: number;
  lastSeenAt: number;
};
