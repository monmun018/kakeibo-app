import React from "react";
import { readFileSync } from "node:fs";
import { join } from "node:path";
import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { I18nProvider } from "../components/i18n-provider";

const mocks = vi.hoisted(() => ({
  cookieValue: undefined as string | undefined,
  read: vi.fn(),
  redirect: vi.fn((destination: string) => {
    throw new Error(`REDIRECT:${destination}`);
  }),
}));

vi.mock("next/headers", () => ({
  cookies: async () => ({ get: () => mocks.cookieValue ? { value: mocks.cookieValue } : undefined }),
}));
vi.mock("server-only", () => ({}));
vi.mock("next/navigation", () => ({
  redirect: mocks.redirect,
  usePathname: () => "/dashboard",
  useRouter: () => ({ replace: vi.fn(), refresh: vi.fn() }),
}));
vi.mock("../auth/session-service", () => ({ sessionService: { read: mocks.read } }));
vi.mock("next/link", () => ({
  default: ({ href, children, ...props }: React.AnchorHTMLAttributes<HTMLAnchorElement> & { href: string }) =>
    <a href={href} {...props}>{children}</a>,
}));

describe("protected server layout", () => {
  beforeEach(() => {
    localStorage.clear();
    mocks.cookieValue = undefined;
    mocks.read.mockReset();
    mocks.redirect.mockClear();
  });

  it("redirects a request without a session cookie to login", async () => {
    const { default: ProtectedLayout } = await import("../app/(protected)/layout");
    await expect(ProtectedLayout({ children: <div /> })).rejects.toThrow("REDIRECT:/");
    expect(mocks.read).not.toHaveBeenCalled();
  });

  it("redirects malformed and stale cookies through the trusted expiry endpoint", async () => {
    const { default: ProtectedLayout } = await import("../app/(protected)/layout");
    mocks.cookieValue = "short";
    await expect(ProtectedLayout({ children: <div /> })).rejects.toThrow("REDIRECT:/api/auth/session-expired");

    mocks.cookieValue = "A".repeat(43);
    mocks.read.mockResolvedValueOnce(null);
    await expect(ProtectedLayout({ children: <div /> })).rejects.toThrow("REDIRECT:/api/auth/session-expired");
  });

  it("renders a recoverable protected error without logging out on Redis failure", async () => {
    const { default: ProtectedLayout } = await import("../app/(protected)/layout");
    mocks.cookieValue = "A".repeat(43);
    mocks.read.mockRejectedValueOnce(new Error("redis unavailable"));
    const view = await ProtectedLayout({ children: <div /> });
    render(<I18nProvider>{view}</I18nProvider>);
    expect(screen.getByRole("alert")).toHaveTextContent("could not verify your session");
    expect(screen.getByRole("heading", { level: 1, name: "Session service unavailable" })).toBeInTheDocument();
    expect(mocks.redirect).not.toHaveBeenCalled();
  });

  it("renders one stable app shell for a valid session", async () => {
    const user = userEvent.setup();
    const { default: ProtectedLayout } = await import("../app/(protected)/layout");
    mocks.cookieValue = "A".repeat(43);
    mocks.read.mockResolvedValueOnce({ userId: "user-1" });
    const view = await ProtectedLayout({ children: <div>Loading child</div> });

    const rendered = render(<I18nProvider>{view}</I18nProvider>);
    expect(screen.getAllByTestId("app-shell")).toHaveLength(1);
    expect(screen.getByText("Loading child")).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: /collapse sidebar/i }));

    const contentView = React.cloneElement(
      view as React.ReactElement<{ children: React.ReactNode }>,
      {},
      <div>Loaded child</div>,
    );
    rendered.rerender(<I18nProvider>{contentView}</I18nProvider>);
    expect(screen.getByText("Loaded child")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: /expand sidebar/i })).toBeInTheDocument();
    expect(screen.getAllByTestId("app-shell")).toHaveLength(1);
  });

  it("keeps the app shell and layout free of browser token auth", () => {
    for (const file of ["components/app-shell.tsx", "app/(protected)/layout.tsx"]) {
      const source = readFileSync(join(process.cwd(), "src", file), "utf8");
      expect(source).not.toMatch(/auth-client|refreshAuth|getAccessToken/);
    }
  });

  it("keeps all protected product routes in the route group", () => {
    for (const route of ["dashboard", "transactions", "accounts", "categories", "budgets", "calendar", "profile", "settings", "tools", "import"]) {
      expect(() => readFileSync(join(process.cwd(), "src/app/(protected)", route, "page.tsx"))).not.toThrow();
    }
  });

  it("keeps route failures inside the app shell content slot", () => {
    const source = readFileSync(join(process.cwd(), "src/app/(protected)/error.tsx"), "utf8");
    expect(source).toContain("reset()");
    expect(source).not.toContain("min-h-screen");
  });
});
