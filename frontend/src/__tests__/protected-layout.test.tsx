vi.mock("server-only", () => ({}));

import React from "react";
import { readFileSync } from "node:fs";
import { render, screen } from "@testing-library/react";
import { createSessionId } from "../auth/cookie";

const { cookieGet, sessionGet, redirect } = vi.hoisted(() => ({
  cookieGet: vi.fn(),
  sessionGet: vi.fn(),
  redirect: vi.fn((path: string) => {
    throw new Error(`REDIRECT:${path}`);
  }),
}));

vi.mock("next/headers", () => ({
  cookies: async () => ({ get: cookieGet }),
}));

vi.mock("next/navigation", () => ({ redirect }));

vi.mock("../auth/redis-session-store", () => ({
  getSessionStore: async () => ({ get: sessionGet }),
}));

vi.mock("../components/app-shell", () => ({
  AppShell: ({ children }: { children: React.ReactNode }) => (
    <div data-testid="app-shell">{children}</div>
  ),
}));

import ProtectedLayout from "../app/(protected)/layout";

describe("ProtectedLayout", () => {
  beforeEach(() => {
    cookieGet.mockReset();
    sessionGet.mockReset();
    redirect.mockClear();
  });

  it("redirects a request without a session to login", async () => {
    cookieGet.mockReturnValue(undefined);

    await expect(ProtectedLayout({ children: <div>Secret</div> })).rejects.toThrow(
      "REDIRECT:/",
    );
    expect(sessionGet).not.toHaveBeenCalled();
  });

  it("clears a stale opaque cookie through the session-expired handler", async () => {
    const id = createSessionId();
    cookieGet.mockReturnValue({ value: id });
    sessionGet.mockResolvedValue(null);

    await expect(ProtectedLayout({ children: <div>Secret</div> })).rejects.toThrow(
      "REDIRECT:/api/auth/session-expired",
    );
  });

  it("renders exactly one shared shell after server-side verification", async () => {
    const id = createSessionId();
    cookieGet.mockReturnValue({ value: id });
    sessionGet.mockResolvedValue({ userId: "u1" });

    render(await ProtectedLayout({ children: <div>Secret</div> }));

    expect(screen.getAllByTestId("app-shell")).toHaveLength(1);
    expect(screen.getByText("Secret")).toBeInTheDocument();
  });

  it("keeps token APIs out of the client shell source", () => {
    const source = readFileSync("src/components/app-shell.tsx", "utf8");
    expect(source).not.toMatch(/auth-client|refreshAuth|getAccessToken/);
  });
});
