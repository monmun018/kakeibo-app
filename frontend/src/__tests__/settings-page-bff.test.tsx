import React from "react";
import { render, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { I18nProvider } from "../components/i18n-provider";
import SettingsPage from "../app/(protected)/settings/page";

const { notificationError } = vi.hoisted(() => ({ notificationError: vi.fn() }));

vi.mock("../components/protected-shell", () => ({
  ProtectedShell: ({ children }: { children: React.ReactNode }) => <div>{children}</div>,
}));
vi.mock("../components/notification-provider", () => ({
  useNotification: () => ({ success: vi.fn(), error: notificationError }),
}));

describe("SettingsPage BFF transport errors", () => {
  beforeEach(() => {
    localStorage.clear();
    notificationError.mockClear();
  });

  it("keeps a rejected settings read as local recovery without raw TypeError UI", async () => {
    vi.stubGlobal("fetch", vi.fn().mockRejectedValue(new TypeError("raw settings read exploded")));

    const view = render(<I18nProvider><SettingsPage /></I18nProvider>);

    await waitFor(() => expect(fetch).toHaveBeenCalledTimes(1));
    expect(view.queryByText(/raw settings read exploded/i)).not.toBeInTheDocument();
    expect(view.getByRole("button", { name: /base currency|tiền tệ cơ sở/i })).toBeInTheDocument();
  });

  it("localizes a rejected settings currency mutation without exposing raw TypeError text", async () => {
    const user = userEvent.setup();
    vi.stubGlobal("fetch", vi.fn()
      .mockResolvedValueOnce({ ok: true, status: 200, json: async () => ({ baseCurrency: "VND" }) })
      .mockRejectedValueOnce(new TypeError("raw settings patch exploded")));

    const view = render(<I18nProvider><SettingsPage /></I18nProvider>);
    await user.click(view.getByRole("button", { name: /base currency|tiền tệ cơ sở/i }));
    await user.click(await view.findByRole("button", { name: "USD" }));

    await waitFor(() => expect(notificationError).toHaveBeenCalledWith(expect.stringMatching(/cannot connect to the system/i)));
    expect(notificationError).not.toHaveBeenCalledWith(expect.stringMatching(/raw settings patch exploded/i));
  });
});
