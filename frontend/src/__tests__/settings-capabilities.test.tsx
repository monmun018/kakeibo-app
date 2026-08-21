import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { I18nProvider } from "../components/i18n-provider";
import { QueryProvider } from "../components/query-provider";
import { getQueryClient } from "../lib/query-client";
import SettingsPage from "../app/(protected)/settings/page";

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
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue(new Response(JSON.stringify({ baseCurrency: "VND" }), { status: 200 })),
    );
  });

  it("keeps supported preferences active and unsupported capabilities inert", async () => {
    const user = userEvent.setup();
    render(
      <QueryProvider>
        <I18nProvider>
          <SettingsPage />
        </I18nProvider>
      </QueryProvider>,
    );
    await waitFor(() => expect(fetch).toHaveBeenCalled());

    expect(screen.getByRole("button", { name: /base currency|tiền tệ cơ sở/i })).toBeEnabled();
    expect(screen.getByRole("button", { name: /^language|ngôn ngữ/i })).toBeEnabled();
    expect(screen.getByRole("switch", { name: /dark theme|giao diện tối/i })).toBeEnabled();
    expect(screen.getByRole("link", { name: /manage profile|quản lý hồ sơ/i })).toHaveAttribute(
      "href",
      "/profile",
    );
    expect(screen.getByRole("link", { name: /change password|đổi mật khẩu/i })).toHaveAttribute(
      "href",
      "/profile",
    );

    const unfinished = [
      /Budget limit alerts|Cảnh báo vượt ngân sách/i,
      /Daily transaction reminder|Nhắc nhở ghi giao dịch/i,
      /Weekly summary|Tóm tắt hàng tuần/i,
      /Credit card reminder|Nhắc nhở thẻ tín dụng/i,
      /Two-factor authentication|Xác thực hai yếu tố/i,
      /App lock|Khoá ứng dụng/i,
      /Upgrade to Premium|Nâng cấp Premium/i,
      /Export data|Xuất dữ liệu/i,
      /Delete account|Xóa tài khoản/i,
    ];
    for (const label of unfinished) {
      const row = screen.getByText(label).closest('[data-setting-state="coming-soon"]');
      expect(row).toHaveAttribute("aria-disabled", "true");
      expect(row).toHaveTextContent("Coming soon");
      expect(within(row as HTMLElement).queryByRole("button")).not.toBeInTheDocument();
      expect(within(row as HTMLElement).queryByRole("switch")).not.toBeInTheDocument();
    }

    await user.click(screen.getByRole("switch", { name: /dark theme|giao diện tối/i }));
    expect(document.documentElement).toHaveClass("dark");
  });

  it("contains no fake destructive, export, premium, or global-save implementation", () => {
    const source = readFileSync(resolve(process.cwd(), "src/app/(protected)/settings/page.tsx"), "utf8");
    expect(source).not.toMatch(/localStorage\.clear|downloadJson|URL\.createObjectURL/);
    expect(source).not.toMatch(/setTwoFaOpen|setPremiumOpen|setDeleteAccountOpen|Export started/);
    expect(source).not.toContain("Lưu cài đặt");
  });
});
