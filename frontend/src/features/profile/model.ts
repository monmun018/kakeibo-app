export type Profile = {
  id: string;
  email: string;
  name?: string;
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
