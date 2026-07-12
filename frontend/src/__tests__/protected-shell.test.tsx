import React from "react";
import { render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { I18nProvider } from "../components/i18n-provider";
import { ProtectedShell } from "../components/protected-shell";
import { AppShell } from "../components/app-shell";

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
    refresh: vi.fn(),
  }),
}));

describe("ProtectedShell", () => {
  beforeEach(() => {
    mockPathname = "/dashboard";
    replaceMock.mockReset();
    localStorage.clear();
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue({
        ok: true,
        json: async () => ({ name: "Test User", email: "test@example.com" }),
      }),
    );
  });

  it("renders the current route title synchronously without a generic header flash", () => {
    render(
      <I18nProvider>
        <AppShell>
        <ProtectedShell title="Dashboard" hideContentHeader>
          <div>Body</div>
        </ProtectedShell>
        </AppShell>
      </I18nProvider>,
    );

    expect(screen.getByRole("heading", { level: 1, name: "Dashboard" })).toBeInTheDocument();
    expect(screen.getAllByRole("link", { name: /new transaction/i }).length).toBeGreaterThan(0);
    expect(screen.getAllByRole("link", { name: /^transactions$/i }).length).toBeGreaterThan(0);
    expect(screen.getByRole("button", { name: /logout/i })).toBeInTheDocument();
  });

  it("keeps transactions active for nested transaction routes", async () => {
    mockPathname = "/transactions/new";

    render(
      <I18nProvider>
        <AppShell>
        <ProtectedShell title="New Transaction" hideContentHeader>
          <div>Body</div>
        </ProtectedShell>
        </AppShell>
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
        <AppShell>
        <ProtectedShell title="Import History" hideContentHeader>
          <div>Body</div>
        </ProtectedShell>
        </AppShell>
      </I18nProvider>,
    );

    await waitFor(() =>
      expect(screen.getByRole("heading", { level: 1, name: "Import PDF" })).toBeInTheDocument(),
    );
    expect(screen.getByText("Import History")).toBeInTheDocument();
    expect(screen.getAllByRole("link", { name: /import pdf/i })[0]).toHaveAttribute("aria-current", "page");
  });

  it("logs out through the BFF without reading browser tokens", async () => {
    const user = userEvent.setup();

    render(
      <I18nProvider>
        <AppShell>
        <ProtectedShell title="Dashboard" hideContentHeader>
          <div>Body</div>
        </ProtectedShell>
        </AppShell>
      </I18nProvider>,
    );

    await user.click(screen.getByRole("button", { name: /logout/i }));
    expect(fetch).toHaveBeenCalledWith("/api/auth/logout", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: "{}",
    });
    expect(replaceMock).toHaveBeenCalledWith("/");
  });

  it.each([
    [415, "unsupported media type"],
    [503, "service unavailable"],
  ])("keeps the shell active when logout returns %s", async (status, statusText) => {
    const user = userEvent.setup();
    vi.mocked(fetch).mockResolvedValueOnce({ ok: false, status, statusText } as Response);
    render(
      <I18nProvider><AppShell><ProtectedShell title="Dashboard"><div>Body</div></ProtectedShell></AppShell></I18nProvider>,
    );

    const button = screen.getByRole("button", { name: /logout/i });
    await user.click(button);
    expect(replaceMock).not.toHaveBeenCalled();
    expect(button).toBeEnabled();
    expect(screen.getByText("Body")).toBeInTheDocument();
  });

  it("keeps the shell active when logout fetch rejects", async () => {
    const user = userEvent.setup();
    vi.mocked(fetch).mockRejectedValueOnce(new TypeError("network down"));
    render(
      <I18nProvider><AppShell><ProtectedShell title="Dashboard"><div>Body</div></ProtectedShell></AppShell></I18nProvider>,
    );

    const button = screen.getByRole("button", { name: /logout/i });
    await user.click(button);
    expect(replaceMock).not.toHaveBeenCalled();
    expect(button).toBeEnabled();
  });

  it("clears stale page metadata synchronously when navigation enters loading content", () => {
    mockPathname = "/dashboard";
    const rendered = render(
      <I18nProvider><AppShell><ProtectedShell title="Dashboard" actions={<button>Old action</button>}><div>Body</div></ProtectedShell></AppShell></I18nProvider>,
    );
    expect(screen.getByRole("button", { name: "Old action" })).toBeInTheDocument();

    mockPathname = "/transactions";
    rendered.rerender(<I18nProvider><AppShell><div>Loading transactions</div></AppShell></I18nProvider>);
    expect(screen.getByRole("heading", { level: 1, name: "Transactions" })).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Old action" })).not.toBeInTheDocument();
  });

  it("removes page actions when an error replaces content on the same route", () => {
    const rendered = render(
      <I18nProvider><AppShell><ProtectedShell title="Dashboard" actions={<button>Save dashboard</button>}><div>Body</div></ProtectedShell></AppShell></I18nProvider>,
    );
    expect(screen.getByRole("button", { name: "Save dashboard" })).toBeInTheDocument();

    rendered.rerender(<I18nProvider><AppShell><div role="alert">Dashboard failed</div></AppShell></I18nProvider>);
    expect(screen.getByRole("heading", { level: 1, name: "Dashboard" })).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Save dashboard" })).not.toBeInTheDocument();
  });

  it("does not let an older metadata cleanup erase the newer publisher", () => {
    function Pages({ old }: { old: boolean }) {
      return <>{old ? <ProtectedShell title="Old page"><div /></ProtectedShell> : null}<ProtectedShell title="New page"><div>New content</div></ProtectedShell></>;
    }
    const rendered = render(<I18nProvider><AppShell><Pages old /></AppShell></I18nProvider>);
    expect(screen.getByText("New page")).toBeInTheDocument();
    rendered.rerender(<I18nProvider><AppShell><Pages old={false} /></AppShell></I18nProvider>);
    expect(screen.getByText("New page")).toBeInTheDocument();
  });

  it("collapses the desktop sidebar without breaking the shell", async () => {
    const user = userEvent.setup();

    render(
      <I18nProvider>
        <AppShell>
        <ProtectedShell title="Dashboard" hideContentHeader>
          <div>Body</div>
        </ProtectedShell>
        </AppShell>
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
        <AppShell>
        <ProtectedShell title="Import PDF" hideContentHeader>
          <div>Body</div>
        </ProtectedShell>
        </AppShell>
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
