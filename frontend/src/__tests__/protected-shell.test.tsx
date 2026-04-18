import React from "react";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { I18nProvider } from "../components/i18n-provider";
import { ProtectedShell } from "../components/protected-shell";

let mockPathname = "/dashboard";
const replaceMock = vi.fn();

vi.mock("next/link", () => ({
  default: ({
    href,
    children,
    ...props
  }: React.AnchorHTMLAttributes<HTMLAnchorElement> & { href: string }) => (
    <a href={href} {...props}>
      {children}
    </a>
  ),
}));

vi.mock("next/navigation", () => ({
  usePathname: () => mockPathname,
  useRouter: () => ({
    replace: replaceMock,
  }),
}));

describe("ProtectedShell", () => {
  beforeEach(() => {
    mockPathname = "/dashboard";
    replaceMock.mockReset();
    localStorage.clear();
    localStorage.setItem("accessToken", "test-token");
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue({
        ok: true,
        json: async () => ({ name: "Test User", email: "test@example.com" }),
      }),
    );
  });

  it("renders desktop shell with navigation and quick capture CTA", async () => {
    render(
      <I18nProvider>
        <ProtectedShell title="Dashboard">
          <div>Body</div>
        </ProtectedShell>
      </I18nProvider>,
    );

    await waitFor(() => expect(screen.getAllByText("Kakeibo").length).toBeGreaterThan(0));
    expect(screen.getAllByText("Dashboard").length).toBeGreaterThan(0);
    expect(screen.getAllByRole("link", { name: /new transaction/i }).length).toBeGreaterThan(0);
    expect(screen.getAllByRole("link", { name: /transaction history/i }).length).toBeGreaterThan(0);
  });

  it("collapses the desktop sidebar without breaking the shell", async () => {
    const user = userEvent.setup();

    render(
      <I18nProvider>
        <ProtectedShell title="Dashboard">
          <div>Body</div>
        </ProtectedShell>
      </I18nProvider>,
    );

    await waitFor(() => expect(screen.getByLabelText(/collapse sidebar/i)).toBeInTheDocument());
    await user.click(screen.getByLabelText(/collapse sidebar/i));

    expect(localStorage.getItem("sidebar-collapsed")).toBe("1");
    expect(screen.getByLabelText(/expand sidebar/i)).toBeInTheDocument();
    expect(screen.getByTitle(/dashboard/i)).toHaveClass("gap-0");
    expect(screen.getByTitle(/new transaction/i)).toHaveClass("gap-0");
  });

  it("opens the mobile more sheet with overflow destinations and utility links", async () => {
    const user = userEvent.setup();
    mockPathname = "/tools/import-pdf";

    render(
      <I18nProvider>
        <ProtectedShell title="Import PDF">
          <div>Body</div>
        </ProtectedShell>
      </I18nProvider>,
    );

    await waitFor(() => expect(screen.getByRole("button", { name: /more/i })).toBeInTheDocument());
    await user.click(screen.getByRole("button", { name: /more/i }));

    expect(screen.getAllByText("Categories").length).toBeGreaterThan(0);
    expect(screen.getAllByText("Settings").length).toBeGreaterThan(0);
    expect(screen.getAllByText("Receipt OCR").length).toBeGreaterThan(0);
  });
});
