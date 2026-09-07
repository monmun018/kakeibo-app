import React from "react";
import { render, screen } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";

const mocks = vi.hoisted(() => ({
  cookieValue: undefined as string | undefined,
  read: vi.fn(),
  redirect: vi.fn((destination: string) => {
    throw new Error(`REDIRECT:${destination}`);
  }),
}));

vi.mock("next/headers", () => ({
  cookies: async () => ({
    get: (name: string) => {
      if (name === "kakeibo_session") {
        return mocks.cookieValue ? { value: mocks.cookieValue } : undefined;
      }
      return undefined;
    },
  }),
}));

vi.mock("next/navigation", () => ({ redirect: mocks.redirect }));
vi.mock("server-only", () => ({}));
vi.mock("../auth/session-service", () => ({ sessionService: { read: mocks.read } }));
vi.mock("../app/(public)/login-page", () => ({
  default: ({ googleClientId }: { googleClientId?: string } = {}) => (
    <div data-testid="login-form" data-google-client-id={googleClientId}>
      Login form
    </div>
  ),
}));

describe("public login page", () => {
  beforeEach(() => {
    mocks.cookieValue = undefined;
    mocks.read.mockReset();
    mocks.redirect.mockClear();
    delete process.env.NEXT_PUBLIC_GOOGLE_CLIENT_ID;
    delete process.env.GOOGLE_CLIENT_ID;
  });

  it("renders the login form for a guest without a session cookie", async () => {
    const { default: PublicPage } = await import("../app/(public)/page");

    render(await PublicPage());

    expect(screen.getByTestId("login-form")).toBeInTheDocument();
    expect(mocks.read).not.toHaveBeenCalled();
  });

  it("passes runtime googleClientId to the login page", async () => {
    process.env.GOOGLE_CLIENT_ID = "runtime-google-client-id";
    const { default: PublicPage } = await import("../app/(public)/page");

    render(await PublicPage());

    expect(screen.getByTestId("login-form")).toHaveAttribute(
      "data-google-client-id",
      "runtime-google-client-id",
    );
  });

  it("falls back to NEXT_PUBLIC_GOOGLE_CLIENT_ID when GOOGLE_CLIENT_ID is unset", async () => {
    process.env.NEXT_PUBLIC_GOOGLE_CLIENT_ID = "fallback-client-id";
    const { default: PublicPage } = await import("../app/(public)/page");

    render(await PublicPage());

    expect(screen.getByTestId("login-form")).toHaveAttribute(
      "data-google-client-id",
      "fallback-client-id",
    );
  });

  it("redirects a user with a live session into the application", async () => {
    mocks.cookieValue = "A".repeat(43);
    mocks.read.mockResolvedValueOnce({ userId: "user-1" });
    const { default: PublicPage } = await import("../app/(public)/page");

    await expect(PublicPage()).rejects.toThrow("REDIRECT:/transactions/new");
    expect(mocks.read).toHaveBeenCalledWith(mocks.cookieValue);
  });

  it("expires a malformed session cookie instead of rendering or looping", async () => {
    mocks.cookieValue = "short";
    const { default: PublicPage } = await import("../app/(public)/page");

    await expect(PublicPage()).rejects.toThrow("REDIRECT:/api/auth/session-expired");
    expect(mocks.read).not.toHaveBeenCalled();
  });

  it("expires a stale session instead of rendering or looping", async () => {
    mocks.cookieValue = "A".repeat(43);
    mocks.read.mockResolvedValueOnce(null);
    const { default: PublicPage } = await import("../app/(public)/page");

    await expect(PublicPage()).rejects.toThrow("REDIRECT:/api/auth/session-expired");
  });

  it("uses the unavailable-session recovery path when session storage fails", async () => {
    mocks.cookieValue = "A".repeat(43);
    mocks.read.mockRejectedValueOnce(new Error("storage unavailable"));
    const { default: PublicPage } = await import("../app/(public)/page");

    await expect(PublicPage()).rejects.toThrow("REDIRECT:/api/auth/session-unavailable");
  });
});
