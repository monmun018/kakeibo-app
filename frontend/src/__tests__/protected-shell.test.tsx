import React from "react";
import { render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { I18nProvider } from "../components/i18n-provider";
import { ProtectedShell } from "../components/protected-shell";
import { clearAuth, setAccessToken } from "../lib/auth-client";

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
    clearAuth();
    setAccessToken("test-token");
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue({
        ok: true,
        json: async () => ({ name: "Test User", email: "test@example.com" }),
      }),
    );
  });

  it("renders desktop shell with synced navigation and header identity", async () => {
    render(
      <I18nProvider>
        <ProtectedShell title="Dashboard" hideContentHeader>
          <div>Body</div>
        </ProtectedShell>
      </I18nProvider>,
    );

    await waitFor(() => expect(screen.getAllByText("Kakeibo").length).toBeGreaterThan(0));
    expect(screen.getByRole("heading", { level: 1, name: "Dashboard" })).toBeInTheDocument();
    expect(screen.getAllByRole("link", { name: /new transaction/i }).length).toBeGreaterThan(0);
    expect(screen.getAllByRole("link", { name: /^transactions$/i }).length).toBeGreaterThan(0);
    expect(screen.getByRole("button", { name: /logout/i })).toBeInTheDocument();
  });

  it("keeps transactions active for nested transaction routes", async () => {
    mockPathname = "/transactions/new";

    render(
      <I18nProvider>
        <ProtectedShell title="New Transaction" hideContentHeader>
          <div>Body</div>
        </ProtectedShell>
      </I18nProvider>,
    );

    await waitFor(() =>
      expect(screen.getByRole("heading", { level: 1, name: "Transactions" })).toBeInTheDocument(),
    );
    expect(screen.getByText("New Transaction")).toBeInTheDocument();
    expect(screen.getAllByRole("link", { name: /^transactions$/i })[0]).toHaveAttribute(
      "aria-current",
      "page",
    );
  });

  it("resolves import history under the import pdf section", async () => {
    mockPathname = "/tools/import-pdf/history";

    render(
      <I18nProvider>
        <ProtectedShell title="Import History" hideContentHeader>
          <div>Body</div>
        </ProtectedShell>
      </I18nProvider>,
    );

    await waitFor(() =>
      expect(screen.getByRole("heading", { level: 1, name: "Import PDF" })).toBeInTheDocument(),
    );
    expect(screen.getByText("Import History")).toBeInTheDocument();
    expect(screen.getAllByRole("link", { name: /import pdf/i })[0]).toHaveAttribute("aria-current", "page");
  });

  it("shows service unavailable instead of protected content when the backend is unreachable", async () => {
    vi.mocked(fetch).mockRejectedValueOnce(new TypeError("Failed to fetch"));

    render(
      <I18nProvider>
        <ProtectedShell title="Dashboard" hideContentHeader>
          <div>Body</div>
        </ProtectedShell>
      </I18nProvider>,
    );

    expect(await screen.findByRole("heading", { name: /we'll be right back/i })).toBeInTheDocument();
    expect(screen.getByText(/service is restarting/i)).toBeInTheDocument();
    expect(screen.getByText(/data and session are safe/i)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: /retry connection/i })).toBeInTheDocument();
    expect(screen.queryByText("Body")).not.toBeInTheDocument();
    expect(replaceMock).not.toHaveBeenCalled();
  });

  it("collapses the desktop sidebar without breaking the shell", async () => {
    const user = userEvent.setup();

    render(
      <I18nProvider>
        <ProtectedShell title="Dashboard" hideContentHeader>
          <div>Body</div>
        </ProtectedShell>
      </I18nProvider>,
    );

    await waitFor(() => expect(screen.getByLabelText(/collapse sidebar/i)).toBeInTheDocument());
    await user.click(screen.getByLabelText(/collapse sidebar/i));

    expect(localStorage.getItem("sidebar-collapsed")).toBe("1");
    expect(screen.getByLabelText(/expand sidebar/i)).toBeInTheDocument();
    expect(screen.getByTitle(/dashboard/i)).toHaveClass("gap-0");
  });

  it("opens and closes the mobile navigation drawer", async () => {
    const user = userEvent.setup();
    mockPathname = "/tools/import-pdf";

    render(
      <I18nProvider>
        <ProtectedShell title="Import PDF" hideContentHeader>
          <div>Body</div>
        </ProtectedShell>
      </I18nProvider>,
    );

    const menuButton = await screen.findByRole("button", { name: /toggle navigation/i });
    await user.click(menuButton);

    const drawer = screen.getByRole("button", { name: /cancel/i }).parentElement;
    expect(drawer).toBeTruthy();
    expect(within(drawer as HTMLElement).getByRole("link", { name: /receipt ocr/i })).toBeInTheDocument();

    await user.keyboard("{Escape}");
    expect(screen.queryByRole("button", { name: /cancel/i })).not.toBeInTheDocument();

    await user.click(menuButton);
    await user.click(screen.getByRole("button", { name: /cancel/i }));
    expect(screen.queryByRole("button", { name: /cancel/i })).not.toBeInTheDocument();
  });
});
