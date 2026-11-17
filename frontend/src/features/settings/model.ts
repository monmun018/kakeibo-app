export type BaseCurrencyProfile = {
  baseCurrency?: string | null;
};

export type UpdateBaseCurrencyInput = {
  baseCurrency: string;
};

export type Profile = {
  id: string;
  email: string;
  name?: string;
  baseCurrency?: string | null;
  googleLinked: boolean;
  hasPassword: boolean;
  createdAt?: string;
  updatedAt?: string;
};

export type UpdateProfileInput = {
  name?: string;
};

export type UpdatePasswordInput = {
  currentPassword?: string;
  newPassword: string;
};

export type BrowserSession = {
  deviceId: string;
  current: boolean;
  trusted: boolean;
  browserLabel: string;
  lastActiveAt: string;
  idleExpiresAt: string;
  absoluteExpiresAt: string;
};
