import React from "react";
import { render, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { I18nProvider } from "../components/i18n-provider";
import { QueryProvider } from "../components/query-provider";
import { getQueryClient } from "../lib/query-client";
import SettingsPage from "../app/(protected)/settings/page";

const { notificationError } = vi.hoisted(() => ({ notificationError: vi.fn() }));

vi.mock("../components/protected-shell", () => ({
  ProtectedShell: ({ children }: { children: React.ReactNode }) => <div>{children}</div>,
}));
vi.mock("../components/notification-provider", () => ({
  useNotification: () => ({ success: vi.fn(), error: notificationError }),
}));

function renderSettingsPage() {
  return render(
    <QueryProvider>
      <I18nProvider>
        <SettingsPage />
      </I18nProvider>
    </QueryProvider>,
  );
}

describe("SettingsPage BFF transport errors", () => {
  beforeEach(() => {
    const qc = getQueryClient();
    qc.clear();
    qc.setDefaultOptions({ queries: { retry: false }, mutations: { retry: false } });
    localStorage.clear();
    notificationError.mockClear();
  });

  it("keeps a rejected settings read as local recovery without raw TypeError UI", async () => {
    vi.stubGlobal("fetch", vi.fn().mockRejectedValue(new TypeError("raw settings read exploded")));

    const view = renderSettingsPage();

    await waitFor(() => expect(fetch).toHaveBeenCalled());
    expect(view.queryByText(/raw settings read exploded/i)).not.toBeInTheDocument();
    expect(view.getByRole("button", { name: /base currency|tiền tệ cơ sở/i })).toBeInTheDocument();
  });

  it("localizes a rejected settings currency mutation without exposing raw TypeError text", async () => {
    const user = userEvent.setup();
    vi.stubGlobal(
      "fetch",
      vi.fn(async (_input: RequestInfo | URL, init?: RequestInit) => {
        const method = init?.method || "GET";
        if (method === "PATCH") {
          throw new TypeError("raw settings patch exploded");
        }
        return new Response(JSON.stringify({ baseCurrency: "VND" }), {
          status: 200,
          headers: { "Content-Type": "application/json" },
        });
      }),
    );

    const view = renderSettingsPage();
    await user.click(view.getByRole("button", { name: /base currency|tiền tệ cơ sở/i }));
    await user.click(await view.findByRole("button", { name: "USD" }));

    await waitFor(() =>
      expect(notificationError).toHaveBeenCalledWith(expect.stringMatching(/cannot connect to the system/i)),
    );
    expect(notificationError).not.toHaveBeenCalledWith(expect.stringMatching(/raw settings patch exploded/i));
  });
});
