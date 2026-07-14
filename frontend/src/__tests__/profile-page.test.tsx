import React from "react";
import { render, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { I18nProvider } from "../components/i18n-provider";
import ProfilePage from "../app/(protected)/profile/page";
import { clearAuth, setAccessToken } from "../lib/auth-client";

vi.mock("../components/protected-shell", () => ({
  ProtectedShell: ({ title, children }: { title: string; children: React.ReactNode }) => (
    <div>
      <h1>{title}</h1>
      {children}
    </div>
  ),
}));

vi.mock("../components/notification-provider", () => ({
  useNotification: () => ({
    success: vi.fn(),
  }),
}));

describe("ProfilePage", () => {
  beforeEach(() => {
    localStorage.clear();
    clearAuth();
    setAccessToken("token");
  });

  it("shows set password state for Google-only users", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue({
        ok: true,
        text: async () =>
          JSON.stringify({
            id: "user-id",
            email: "user@example.com",
            name: "User",
            googleLinked: true,
            hasPassword: false,
          }),
      }),
    );

    const view = render(
      <I18nProvider>
        <ProfilePage />
      </I18nProvider>,
    );

    await waitFor(() => expect(view.getByRole("heading", { name: /set password/i })).toBeInTheDocument());
    expect(view.queryByLabelText(/current password/i)).not.toBeInTheDocument();
    expect(view.getByText(/currently signs in with google only/i)).toBeInTheDocument();
  });

  it("keeps change password state for users with local password", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue({
        ok: true,
        text: async () =>
          JSON.stringify({
            id: "user-id",
            email: "user@example.com",
            name: "User",
            googleLinked: true,
            hasPassword: true,
          }),
      }),
    );

    const view = render(
      <I18nProvider>
        <ProfilePage />
      </I18nProvider>,
    );

    await waitFor(() => expect(view.getByRole("heading", { name: /change password/i })).toBeInTheDocument());
    expect(view.getByLabelText(/current password/i)).toBeInTheDocument();
  });
});
