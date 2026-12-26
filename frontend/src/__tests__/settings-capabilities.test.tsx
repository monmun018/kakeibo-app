import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { act, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { I18nProvider } from "../components/i18n-provider";
import { QueryProvider } from "../components/query-provider";
import { getQueryClient } from "../lib/query-client";
import { AppShell } from "../components/app-shell";
import SettingsPage from "../app/(protected)/settings/page";

vi.mock("next/navigation", async () => ({
  usePathname: () => "/settings",
  useSearchParams: (await import("./settings-navigation")).useTestSearchParams,
}));

vi.mock("../components/protected-shell", () => ({
  ProtectedShell: ({ children }: { children: React.ReactNode }) => <>{children}</>,
}));
vi.mock("../components/notification-provider", () => ({
  useNotification: () => ({ success: vi.fn(), error: vi.fn(), info: vi.fn() }),
}));

describe("Settings capability states", () => {
  beforeEach(() => {
    const qc = getQueryClient();
    qc.clear();
    qc.setDefaultOptions({ queries: { retry: false }, mutations: { retry: false } });
    localStorage.clear();
    window.history.replaceState(null, "", "/settings");
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue(new Response(JSON.stringify({ baseCurrency: "VND" }), { status: 200 })),
    );
  });

  it("follows same-route changes of the section parameter and resets search", () => {
    render(
      <QueryProvider>
        <I18nProvider>
          <SettingsPage />
        </I18nProvider>
      </QueryProvider>,
    );
    fireEvent.change(screen.getByRole("searchbox"), { target: { value: "currency" } });
    act(() => window.history.replaceState(null, "", "/settings?section=account"));
    expect(screen.getByRole("link", { name: /manage profile/i })).toBeInTheDocument();
    act(() => window.history.replaceState(null, "", "/settings?section=invalid"));
    expect(screen.getByRole("combobox", { name: /base currency/i })).toBeInTheDocument();
  });

  it("discards unsaved passwords when leaving mobile security", () => {
    window.history.replaceState(null, "", "/settings?section=security");
    render(
      <QueryProvider>
        <I18nProvider>
          <AppShell device="mobile">
            <SettingsPage />
          </AppShell>
        </I18nProvider>
      </QueryProvider>,
    );
    fireEvent.change(screen.getByLabelText("Current password"), { target: { value: "synthetic-draft" } });
    fireEvent.click(within(screen.getByRole("banner")).getByRole("button", { name: "Settings" }));
    expect(screen.queryByLabelText("Current password")).not.toBeInTheDocument();
    fireEvent.click(screen.getAllByRole("button", { name: "Security" })[0]);
    expect(screen.getByLabelText("Current password")).toHaveValue("");
  });

  it.each([
    ["vi", "Xóa tìm kiếm"],
    ["ja", "検索をクリア"],
    ["en", "Clear search"],
  ])("localizes the clear button in %s", (lang, label) => {
    localStorage.setItem("lang", lang);
    render(
      <QueryProvider>
        <I18nProvider>
          <SettingsPage />
        </I18nProvider>
      </QueryProvider>,
    );
    const search = screen.getByRole("searchbox");
    fireEvent.change(search, { target: { value: "x".repeat(80) } });
    fireEvent.click(screen.getByRole("button", { name: label }));
    expect(search).toHaveValue("");
  });

  it("styles the active desktop Settings nav item with the Kakeibo mint brand theme", () => {
    render(
      <QueryProvider>
        <I18nProvider>
          <SettingsPage />
        </I18nProvider>
      </QueryProvider>,
    );

    const activeItem = screen
      .getAllByRole("button", { name: /^preferences$/i })
      .find((button) => button.getAttribute("aria-current") === "page");
    expect(activeItem).toBeDefined();
    expect(activeItem).toHaveClass(
      "bg-[rgba(218,244,235,0.78)]",
      "text-[var(--brand-strong)]",
      "focus-visible:ring-[var(--focus-ring)]",
    );
    expect(activeItem).not.toHaveClass("bg-[var(--color-surface-muted)]");
  });

  it("keeps supported preferences active inline and unsupported capabilities inert across sections", async () => {
    render(
      <QueryProvider>
        <I18nProvider>
          <SettingsPage />
        </I18nProvider>
      </QueryProvider>,
    );
    await waitFor(() => expect(fetch).toHaveBeenCalled());

    expect(screen.getByRole("combobox", { name: /base currency|tiền tệ cơ sở/i })).toBeEnabled();
    expect(screen.getByRole("combobox", { name: /^language|ngôn ngữ/i })).toBeEnabled();
    expect(screen.queryByRole("switch", { name: /dark theme|giao diện tối/i })).not.toBeInTheDocument();

    // Account section keeps link to /profile and inline display name editor
    fireEvent.click(screen.getAllByRole("button", { name: /^account|tài khoản/i })[0]);
    expect(screen.getByRole("link", { name: /manage profile|quản lý hồ sơ/i })).toHaveAttribute(
      "href",
      "/profile",
    );

    const expectComingSoon = (labels: RegExp[]) => {
      for (const label of labels) {
        const row = screen.getByText(label).closest('[data-setting-state="coming-soon"]');
        expect(row).toHaveAttribute("aria-disabled", "true");
        expect(row).toHaveTextContent("Coming soon");
        expect(within(row as HTMLElement).queryByRole("button")).not.toBeInTheDocument();
        expect(within(row as HTMLElement).queryByRole("switch")).not.toBeInTheDocument();
      }
    };

    fireEvent.click(screen.getAllByRole("button", { name: /^notifications|thông báo/i })[0]);
    expectComingSoon([
      /Budget limit alerts|Cảnh báo vượt ngân sách/i,
      /Daily transaction reminder|Nhắc nhở ghi giao dịch/i,
      /Weekly summary|Tóm tắt hàng tuần/i,
      /Credit card reminder|Nhắc nhở thẻ tín dụng/i,
    ]);

    fireEvent.click(screen.getAllByRole("button", { name: /^security|bảo mật/i })[0]);
    expectComingSoon([/Two-factor authentication|Xác thực hai yếu tố/i, /App lock|Khoá ứng dụng/i]);

    fireEvent.click(screen.getAllByRole("button", { name: /data & info|dữ liệu & thông tin/i })[0]);
    expect(
      screen.getAllByRole("link", { name: /^open|mở$/i }).map((link) => link.getAttribute("href")),
    ).toEqual(["/tools/backup", "/tools/export"]);
    expectComingSoon([/Upgrade to Premium|Nâng cấp Premium/i, /Delete account|Xóa tài khoản/i]);
  });

  it("filters settings via the search box and navigates to the matched section", async () => {
    render(
      <QueryProvider>
        <I18nProvider>
          <SettingsPage />
        </I18nProvider>
      </QueryProvider>,
    );
    await waitFor(() => expect(fetch).toHaveBeenCalled());

    const searchInput = screen.getByRole("searchbox", { name: /search settings|tìm cài đặt/i });
    fireEvent.change(searchInput, { target: { value: "password" } });

    const resultButton = await screen.findByRole("button", { name: /change password/i });
    fireEvent.click(resultButton);

    expect(screen.getByRole("heading", { level: 2, name: /security/i })).toBeInTheDocument();
  });

  it("contains no fake destructive, export, premium, or global-save implementation", () => {
    const source = readFileSync(resolve(process.cwd(), "src/app/(protected)/settings/page.tsx"), "utf8");
    expect(source).not.toMatch(/localStorage\.clear|downloadJson|URL\.createObjectURL/);
    expect(source).not.toMatch(/setTwoFaOpen|setPremiumOpen|setDeleteAccountOpen|Export started/);
    expect(source).not.toContain("Lưu cài đặt");
  });

  it("signs out another browser only after verifying the password for that device", async () => {
    const deviceId = "00000000-0000-7000-8000-000000000501";
    const target = `session:revoke:${deviceId}`;
    let signedOut = false;
    const fetchMock = vi.fn(async (path: string, init?: RequestInit) => {
      if (path === "/api/bff/users/me/sessions") {
        return Response.json({
          sessions: signedOut
            ? []
            : [
                {
                  deviceId,
                  browserLabel: "Firefox on Windows",
                  current: false,
                  trusted: true,
                  lastActiveAt: "2026-11-16T15:00:00Z",
                  absoluteExpiresAt: "2027-01-16T15:00:00Z",
                },
              ],
        });
      }
      if (path.endsWith(`/sessions/${deviceId}/revoke`)) {
        if (new Headers(init?.headers).get("X-Reauth-Grant") === "single-use-grant") {
          signedOut = true;
          return Response.json({ deviceId, revokedCurrentSession: false });
        }
        return Response.json(
          {
            error: {
              code: "REAUTH_REQUIRED",
              details: { action: "REVOKE_SESSION", target, allowedMethods: ["PASSWORD"] },
            },
          },
          { status: 403 },
        );
      }
      if (path === "/api/auth/reauth/verify-password") {
        const body = JSON.parse(String(init?.body));
        if (body.currentPassword !== "current-password") {
          return Response.json({ error: { code: "REAUTH_INVALID_PASSWORD" } }, { status: 400 });
        }
        return Response.json({ verified: true, grantId: "single-use-grant" });
      }
      return Response.json({ baseCurrency: "VND" });
    });
    vi.stubGlobal("fetch", fetchMock);

    render(
      <QueryProvider>
        <I18nProvider>
          <SettingsPage />
        </I18nProvider>
      </QueryProvider>,
    );

    fireEvent.click(screen.getAllByRole("button", { name: /^security|bảo mật/i })[0]);

    const browser = await screen.findByText("Firefox on Windows");
    fireEvent.click(within(browser.closest("li")!).getByRole("button", { name: /sign out/i }));
    const dialog = await screen.findByRole("dialog", { name: "Confirm your identity" });
    const passwordInput = within(dialog).getByLabelText("Current password");
    const verify = within(dialog).getByRole("button", { name: "Verify and continue" });
    fireEvent.change(passwordInput, { target: { value: "wrong-password" } });
    fireEvent.click(verify);
    expect(await within(dialog).findByRole("alert")).toHaveTextContent("The current password is incorrect.");
    expect(signedOut).toBe(false);

    fireEvent.change(passwordInput, { target: { value: "current-password" } });
    fireEvent.click(verify);
    await waitFor(() => expect(screen.queryByText("Firefox on Windows")).not.toBeInTheDocument());
    expect(signedOut).toBe(true);
    expect(fetchMock).toHaveBeenCalledWith(
      "/api/auth/reauth/verify-password",
      expect.objectContaining({
        body: JSON.stringify({ action: "REVOKE_SESSION", target, currentPassword: "current-password" }),
      }),
    );
  });
});
