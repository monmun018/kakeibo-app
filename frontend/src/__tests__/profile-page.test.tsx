import React from "react";
import { render, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { I18nProvider } from "../components/i18n-provider";
import { QueryProvider } from "../components/query-provider";
import { getQueryClient } from "../lib/query-client";
import ProfilePage from "../app/(protected)/profile/page";

const { navigateToSessionExpired } = vi.hoisted(() => ({ navigateToSessionExpired: vi.fn() }));

vi.mock("../lib/bff-navigation", () => ({ navigateToSessionExpired }));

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

function renderProfilePage() {
  return render(
    <QueryProvider>
      <I18nProvider>
        <ProfilePage />
      </I18nProvider>
    </QueryProvider>,
  );
}

describe("ProfilePage", () => {
  beforeEach(() => {
    const qc = getQueryClient();
    qc.clear();
    qc.setDefaultOptions({ queries: { retry: false }, mutations: { retry: false } });
    localStorage.clear();
    localStorage.setItem("session-marker", "preserved");
    navigateToSessionExpired.mockClear();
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

    const view = renderProfilePage();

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

    const view = renderProfilePage();

    await waitFor(() => expect(view.getByRole("heading", { name: /change password/i })).toBeInTheDocument());
    expect(view.getByLabelText(/current password/i)).toBeInTheDocument();
  });

  it("reads and updates the profile through same-origin BFF requests without browser authorization", async () => {
    const user = userEvent.setup();
    const fetchMock = vi.fn(async (_input: RequestInfo | URL, init?: RequestInit) => {
      const method = init?.method || "GET";
      if (method === "PATCH") {
        return {
          ok: true,
          status: 200,
          text: async () =>
            JSON.stringify({
              id: "user-id",
              email: "user@example.com",
              name: "After",
              googleLinked: false,
              hasPassword: true,
            }),
        };
      }
      return {
        ok: true,
        status: 200,
        text: async () =>
          JSON.stringify({
            id: "user-id",
            email: "user@example.com",
            name: "Before",
            googleLinked: false,
            hasPassword: true,
          }),
      };
    });
    vi.stubGlobal("fetch", fetchMock);

    const view = renderProfilePage();

    const name = await view.findByLabelText(/display name/i);
    await waitFor(() => expect(name).toHaveValue("Before"));
    await user.clear(name);
    await user.type(name, "After");
    await user.click(view.getAllByRole("button", { name: /save profile/i })[1]);

    await waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(3));
    for (const [url, init] of fetchMock.mock.calls) {
      expect(url).toBe("/api/bff/users/me");
      expect(init).toMatchObject({ credentials: "same-origin" });
      expect(new Headers(init?.headers).has("Authorization")).toBe(false);
    }
    expect(fetchMock.mock.calls[1]?.[1]).toMatchObject({
      method: "PATCH",
      body: JSON.stringify({ name: "After" }),
    });
    expect(new Headers(fetchMock.mock.calls[1]?.[1]?.headers).get("Content-Type")).toBe("application/json");
  });

  it("keeps a 503 profile read as recoverable page content", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue({
        ok: false,
        status: 503,
        text: async () => JSON.stringify({ error: { code: "FEATURE_TEMP_DISABLED" } }),
      }),
    );

    const view = renderProfilePage();

    expect(await view.findByText(/feature temporarily unavailable/i)).toBeInTheDocument();
    expect(navigateToSessionExpired).not.toHaveBeenCalled();
    expect(localStorage.getItem("session-marker")).toBe("preserved");
  });

  it("uses the shared redirect for a 401 profile mutation without clearing browser auth state", async () => {
    const user = userEvent.setup();
    const fetchMock = vi
      .fn()
      .mockResolvedValueOnce({
        ok: true,
        status: 200,
        text: async () =>
          JSON.stringify({
            id: "user-id",
            email: "user@example.com",
            name: "Before",
            googleLinked: false,
            hasPassword: true,
          }),
      })
      .mockResolvedValueOnce({
        ok: false,
        status: 401,
        text: async () => JSON.stringify({ error: { code: "INTERNAL_ERROR" } }),
      });
    vi.stubGlobal("fetch", fetchMock);

    const view = renderProfilePage();
    const name = await view.findByLabelText(/display name/i);
    await waitFor(() => expect(name).toHaveValue("Before"));
    await user.clear(name);
    await user.type(name, "After");
    await user.click(view.getAllByRole("button", { name: /save profile/i })[1]);

    await waitFor(() => expect(navigateToSessionExpired).toHaveBeenCalledTimes(1));
    expect(await view.findByText(/request could not be processed/i)).toBeInTheDocument();
    expect(localStorage.getItem("session-marker")).toBe("preserved");
  });

  it("localizes a rejected profile read without exposing the raw transport error", async () => {
    vi.stubGlobal("fetch", vi.fn().mockRejectedValue(new TypeError("raw socket exploded")));

    const view = renderProfilePage();

    expect(await view.findByText(/cannot connect to the system/i)).toBeInTheDocument();
    expect(view.queryByText(/raw socket exploded/i)).not.toBeInTheDocument();
  });

  it("localizes a rejected profile mutation without exposing the raw transport error", async () => {
    const user = userEvent.setup();
    vi.stubGlobal(
      "fetch",
      vi
        .fn()
        .mockResolvedValueOnce({
          ok: true,
          status: 200,
          text: async () =>
            JSON.stringify({
              id: "user-id",
              email: "user@example.com",
              name: "Before",
              googleLinked: false,
              hasPassword: true,
            }),
        })
        .mockRejectedValueOnce(new TypeError("raw patch exploded")),
    );

    const view = renderProfilePage();
    const name = await view.findByLabelText(/display name/i);
    await waitFor(() => expect(name).toHaveValue("Before"));
    await user.clear(name);
    await user.type(name, "After");
    await user.click(view.getAllByRole("button", { name: /save profile/i })[1]);

    expect(await view.findByText(/cannot connect to the system/i)).toBeInTheDocument();
    expect(view.queryByText(/raw patch exploded/i)).not.toBeInTheDocument();
  });
});
