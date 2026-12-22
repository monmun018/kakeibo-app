import React from "react";
import { render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { I18nProvider } from "../components/i18n-provider";
import { NotificationProvider } from "../components/notification-provider";
import { AppShell } from "../components/app-shell";
import { QueryProvider } from "../components/query-provider";
import { getQueryClient } from "../lib/query-client";
import { navigateToLogin } from "../lib/bff-navigation";
import { ProfileScreen, profileKeys } from "../features/profile";
import { SettingsScreen, settingsKeys } from "../features/settings";
import ToolsLandingPage from "../app/(protected)/tools/page";
import ExportPage from "../app/(protected)/tools/export/page";
import BackupPage from "../app/(protected)/tools/backup/page";
import CsvPage from "../app/(protected)/tools/csv/page";
import LegacyImportCsvRedirectPage from "../app/(protected)/tools/import-csv/page";
import ImportPdfPage from "../app/(protected)/tools/import-pdf/page";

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

let mockPathname = "/profile";
const mockRedirect = vi.fn((url: string) => {
  void url;
  throw new Error("NEXT_REDIRECT");
});

vi.mock("next/navigation", async () => ({
  useSearchParams: (await import("./settings-navigation")).useTestSearchParams,
  usePathname: () => mockPathname,
  useRouter: () => ({
    replace: vi.fn(),
    refresh: vi.fn(),
  }),
  redirect: (url: string) => mockRedirect(url),
}));

const mockProfile = {
  id: "user-123",
  email: "user@example.com",
  name: "Nguyễn Văn A",
  baseCurrency: "VND",
  googleLinked: false,
  hasPassword: true,
  createdAt: "2026-01-01T00:00:00Z",
  updatedAt: "2026-08-01T00:00:00Z",
};

vi.mock("../lib/bff-navigation", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../lib/bff-navigation")>()),
  navigateToLogin: vi.fn(),
}));

const mockCategories = [
  {
    id: "cat-inc-1",
    name: "Lương tháng",
    type: "income",
    icon: "banknote",
    color: "#10b981",
  },
  {
    id: "cat-exp-1",
    name: "Ăn uống",
    type: "expense",
    icon: "food",
    color: "#f59e0b",
  },
];

function renderWithShell(ui: React.ReactElement) {
  return render(
    <QueryProvider>
      <I18nProvider>
        <NotificationProvider>
          <AppShell>{ui}</AppShell>
        </NotificationProvider>
      </I18nProvider>
    </QueryProvider>,
  );
}

describe("Profile & Settings Feature Integration", () => {
  beforeEach(() => {
    const qc = getQueryClient();
    qc.clear();
    qc.setDefaultOptions({ queries: { retry: false }, mutations: { retry: false } });
    localStorage.clear();
  });

  describe("Query Keys contract", () => {
    it("provides stable key structures for profileKeys", () => {
      expect(profileKeys.all).toEqual(["profile"]);
      expect(profileKeys.me()).toEqual(["profile", "me"]);
    });

    it("provides stable key structures for settingsKeys", () => {
      expect(settingsKeys.all).toEqual(["settings"]);
      expect(settingsKeys.user()).toEqual(["settings", "user"]);
    });
  });

  describe("ProfileScreen", () => {
    beforeEach(() => {
      mockPathname = "/profile";
    });

    it("renders profile screen inside app shell and updates header title", async () => {
      vi.stubGlobal(
        "fetch",
        vi.fn().mockResolvedValue(
          new Response(JSON.stringify(mockProfile), {
            status: 200,
            headers: { "Content-Type": "application/json" },
          }),
        ),
      );

      renderWithShell(<ProfileScreen />);

      // Top header renders localized title
      await waitFor(() => {
        expect(screen.getByRole("heading", { level: 1, name: "Profile" })).toBeInTheDocument();
      });

      // Profile details render
      expect(await screen.findByDisplayValue("Nguyễn Văn A")).toBeInTheDocument();
      expect(screen.getAllByText("user@example.com")[0]).toBeInTheDocument();
    });

    it("uses the inverse text token throughout the profile hero", async () => {
      vi.stubGlobal(
        "fetch",
        vi.fn().mockResolvedValue(
          new Response(JSON.stringify(mockProfile), {
            status: 200,
            headers: { "Content-Type": "application/json" },
          }),
        ),
      );

      renderWithShell(<ProfileScreen />);

      const heroName = await screen.findByText("Nguyễn Văn A");
      const hero = heroName.closest("section");
      expect(hero).not.toBeNull();
      expect(hero).toHaveClass("text-[var(--color-text-inverse)]");
      expect(heroName).toHaveClass("text-[var(--color-text-inverse)]");
      expect(within(hero!).getByText("user@example.com")).toHaveClass("text-[var(--color-text-inverse)]/76");
      expect(within(hero!).getByRole("button", { name: /save profile/i })).toHaveClass(
        "text-[var(--color-text-inverse)]",
      );
    });

    it("updates display name through useUpdateProfileMutation", async () => {
      const user = userEvent.setup();
      const fetchMock = vi.fn(async (_url: RequestInfo | URL, init?: RequestInit) => {
        const method = init?.method || "GET";
        if (method === "PATCH") {
          return new Response(JSON.stringify({ ...mockProfile, name: "Nguyễn Văn B" }), {
            status: 200,
            headers: { "Content-Type": "application/json" },
          });
        }
        return new Response(JSON.stringify(mockProfile), {
          status: 200,
          headers: { "Content-Type": "application/json" },
        });
      });
      vi.stubGlobal("fetch", fetchMock);

      renderWithShell(<ProfileScreen />);

      const nameInput = await screen.findByDisplayValue("Nguyễn Văn A");
      await user.clear(nameInput);
      await user.type(nameInput, "Nguyễn Văn B");

      const saveButtons = screen.getAllByRole("button", { name: /save profile/i });
      await user.click(saveButtons[saveButtons.length - 1]);

      await waitFor(() => {
        expect(fetchMock).toHaveBeenCalledWith(
          "/api/bff/users/me",
          expect.objectContaining({
            method: "PATCH",
            body: JSON.stringify({ name: "Nguyễn Văn B" }),
          }),
        );
      });
    });

    it("verifies the submitted current password before changing it and returning to login", async () => {
      const user = userEvent.setup();
      const fetchMock = vi.fn(async (url: RequestInfo | URL, init?: RequestInit) => {
        const urlStr = String(url);
        if (urlStr === "/api/auth/reauth/verify-password") {
          return Response.json({ verified: true, grantId: "password-grant" });
        }
        if (urlStr === "/api/bff/users/me/password") {
          if (new Headers(init?.headers).get("X-Reauth-Grant") === "password-grant") {
            return new Response(null, { status: 204 });
          }
          return Response.json(
            {
              error: {
                code: "REAUTH_REQUIRED",
                details: {
                  action: "CHANGE_PASSWORD",
                  target: "users:me:password",
                  allowedMethods: ["PASSWORD"],
                },
              },
            },
            { status: 403 },
          );
        }
        return new Response(JSON.stringify(mockProfile), {
          status: 200,
          headers: { "Content-Type": "application/json" },
        });
      });
      vi.stubGlobal("fetch", fetchMock);

      renderWithShell(<ProfileScreen />);

      const currentPwdInput = await screen.findByLabelText(/current password/i);
      const newPwdInput = screen.getByLabelText(/new password/i);

      await user.type(currentPwdInput, "old-password123");
      await user.type(newPwdInput, "new-password123");

      const updatePwdBtn = screen.getByRole("button", { name: /update password/i });
      await user.click(updatePwdBtn);

      await waitFor(() => {
        expect(navigateToLogin).toHaveBeenCalled();
        expect(fetchMock).toHaveBeenCalledWith(
          "/api/auth/reauth/verify-password",
          expect.objectContaining({
            body: JSON.stringify({
              action: "CHANGE_PASSWORD",
              target: "users:me:password",
              currentPassword: "old-password123",
            }),
          }),
        );
      });
      const updates = fetchMock.mock.calls.filter(([url]) => url === "/api/bff/users/me/password");
      expect(updates).toHaveLength(2);
      expect(updates[1][1]?.body).toEqual(updates[0][1]?.body);
    });
  });

  describe("SettingsScreen", () => {
    beforeEach(() => {
      mockPathname = "/settings";
      window.history.replaceState(null, "", "/settings");
    });

    it("renders settings screen and sets page header title", async () => {
      vi.stubGlobal(
        "fetch",
        vi.fn(async (url: RequestInfo | URL) => {
          const urlStr = String(url);
          if (urlStr.endsWith("/categories")) {
            return new Response(JSON.stringify(mockCategories), {
              status: 200,
              headers: { "Content-Type": "application/json" },
            });
          }
          return new Response(JSON.stringify(mockProfile), {
            status: 200,
            headers: { "Content-Type": "application/json" },
          });
        }),
      );

      renderWithShell(<SettingsScreen />);

      await waitFor(() => {
        expect(screen.getByRole("heading", { level: 1, name: "Settings" })).toBeInTheDocument();
      });

      expect(screen.getByRole("combobox", { name: /base currency/i })).toBeInTheDocument();
      expect(screen.getByRole("combobox", { name: /^language/i })).toBeInTheDocument();
      expect(screen.queryByRole("switch", { name: /dark theme/i })).not.toBeInTheDocument();
    });

    it("changes base currency via inline select mutation", async () => {
      const user = userEvent.setup();
      const fetchMock = vi.fn(async (url: RequestInfo | URL, init?: RequestInit) => {
        const method = init?.method || "GET";
        const urlStr = String(url);
        if (urlStr.endsWith("/categories")) {
          return new Response(JSON.stringify(mockCategories), {
            status: 200,
            headers: { "Content-Type": "application/json" },
          });
        }
        if (method === "PATCH") {
          return new Response(JSON.stringify({ ...mockProfile, baseCurrency: "JPY" }), {
            status: 200,
            headers: { "Content-Type": "application/json" },
          });
        }
        return new Response(JSON.stringify(mockProfile), {
          status: 200,
          headers: { "Content-Type": "application/json" },
        });
      });
      vi.stubGlobal("fetch", fetchMock);

      renderWithShell(<SettingsScreen />);

      const currencySelect = await screen.findByRole("combobox", { name: /base currency/i });
      await user.selectOptions(currencySelect, "JPY");

      await waitFor(() => {
        expect(fetchMock).toHaveBeenCalledWith(
          "/api/bff/users/me",
          expect.objectContaining({
            method: "PATCH",
            body: JSON.stringify({ baseCurrency: "JPY" }),
          }),
        );
      });
    });

    it("manages income categories inline using category mutations", async () => {
      const user = userEvent.setup();
      const fetchMock = vi.fn(async (url: RequestInfo | URL, init?: RequestInit) => {
        const method = init?.method || "GET";
        const urlStr = String(url);
        if (urlStr.endsWith("/categories") && method === "POST") {
          return new Response(
            JSON.stringify({
              id: "cat-inc-2",
              name: "Thưởng",
              type: "income",
              icon: "dots",
              color: "#10b981",
            }),
            { status: 200, headers: { "Content-Type": "application/json" } },
          );
        }
        if (urlStr.endsWith("/categories")) {
          return new Response(JSON.stringify(mockCategories), {
            status: 200,
            headers: { "Content-Type": "application/json" },
          });
        }
        return new Response(JSON.stringify(mockProfile), {
          status: 200,
          headers: { "Content-Type": "application/json" },
        });
      });
      vi.stubGlobal("fetch", fetchMock);

      renderWithShell(<SettingsScreen />);

      const incomeTabs = await screen.findAllByRole("button", { name: /income categories/i });
      await user.click(incomeTabs[0]);

      expect(await screen.findByText("Lương tháng")).toBeInTheDocument();
      // Expense category is filtered out
      expect(screen.queryByText("Ăn uống")).not.toBeInTheDocument();

      // Add a new income category
      const input = screen.getByRole("textbox");
      await user.type(input, "Thưởng");
      const addBtn = screen.getByRole("button", { name: /^add$/i });
      await user.click(addBtn);

      await waitFor(() => {
        expect(fetchMock).toHaveBeenCalledWith(
          "/api/bff/categories",
          expect.objectContaining({
            method: "POST",
            body: JSON.stringify({
              name: "Thưởng",
              type: "income",
              icon: "dots",
              color: "#10b981",
            }),
          }),
        );
      });
    });
  });

  describe("Tools Hub & Subpages Page Headers", () => {
    it("renders Tools landing page and sets PageHeader title", async () => {
      mockPathname = "/tools";
      renderWithShell(<ToolsLandingPage />);

      await waitFor(() => {
        const topHeader = screen.getByTestId("app-shell-top-header");
        expect(within(topHeader).getByRole("heading", { name: /tools|công cụ/i })).toBeInTheDocument();
      });
      expect(screen.getByText("Import statement")).toBeInTheDocument();
      expect(screen.getByText("Receipts OCR")).toBeInTheDocument();
      expect(screen.getAllByText("CSV")[0]).toBeInTheDocument();
      expect(screen.getAllByText("Export dữ liệu")[0]).toBeInTheDocument();
      expect(screen.getAllByText("Sao lưu & Phục hồi")[0]).toBeInTheDocument();
    });

    it("renders Export page and sets PageHeader title", async () => {
      mockPathname = "/tools/export";
      vi.stubGlobal(
        "fetch",
        vi.fn().mockResolvedValue(
          new Response(JSON.stringify({ items: [] }), {
            status: 200,
            headers: { "Content-Type": "application/json" },
          }),
        ),
      );

      renderWithShell(<ExportPage />);

      await waitFor(() => {
        const topHeader = screen.getByTestId("app-shell-top-header");
        expect(within(topHeader).getByRole("heading", { name: "Export dữ liệu" })).toBeInTheDocument();
      });
    });

    it("renders Backup page and sets PageHeader title", async () => {
      mockPathname = "/tools/backup";
      renderWithShell(<BackupPage />);

      await waitFor(() => {
        const topHeader = screen.getByTestId("app-shell-top-header");
        expect(within(topHeader).getByRole("heading", { name: "Sao lưu & Phục hồi" })).toBeInTheDocument();
      });
    });

    it("renders CSV page and sets PageHeader title", async () => {
      mockPathname = "/tools/csv";
      vi.stubGlobal(
        "fetch",
        vi.fn().mockResolvedValue(
          new Response(JSON.stringify([]), {
            status: 200,
            headers: { "Content-Type": "application/json" },
          }),
        ),
      );

      renderWithShell(<CsvPage />);

      await waitFor(() => {
        const topHeader = screen.getByTestId("app-shell-top-header");
        expect(within(topHeader).getByRole("heading", { name: "CSV" })).toBeInTheDocument();
      });
    });

    it("redirects legacy /tools/import-csv route to /tools/csv", () => {
      mockRedirect.mockClear();
      expect(() => LegacyImportCsvRedirectPage()).toThrow("NEXT_REDIRECT");
      expect(mockRedirect).toHaveBeenCalledWith("/tools/csv");
    });

    it("redirects Import PDF to its history page", () => {
      mockRedirect.mockClear();
      expect(() => ImportPdfPage()).toThrow("NEXT_REDIRECT");
      expect(mockRedirect).toHaveBeenCalledWith("/tools/import-pdf/history");
    });
  });
});
