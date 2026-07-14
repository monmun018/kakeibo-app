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
  }),
}));

describe("ProtectedShell", () => {
  beforeEach(() => {
    mockPathname = "/dashboard";
    replaceMock.mockReset();
    localStorage.clear();
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(new Response(null, { status: 204 })));
  });

  it("renders desktop shell with synced navigation and header identity", async () => {
    render(
      <I18nProvider>
        <AppShell title="Dashboard">
          <ProtectedShell title="Dashboard" hideContentHeader>
            <div>Body</div>
          </ProtectedShell>
        </AppShell>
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
        <AppShell title="New Transaction">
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
        <AppShell title="Import History">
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

  it("does not perform a client-side session check before rendering content", async () => {
    render(
      <I18nProvider>
        <AppShell title="Dashboard">
          <ProtectedShell title="Dashboard" hideContentHeader>
            <div>Body</div>
          </ProtectedShell>
        </AppShell>
      </I18nProvider>,
    );

    expect(screen.getByText("Body")).toBeInTheDocument();
    expect(fetch).not.toHaveBeenCalled();
    expect(replaceMock).not.toHaveBeenCalled();
  });

  it("collapses the desktop sidebar without breaking the shell", async () => {
    const user = userEvent.setup();

    render(
      <I18nProvider>
        <AppShell title="Dashboard">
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
        <AppShell title="Import PDF">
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
