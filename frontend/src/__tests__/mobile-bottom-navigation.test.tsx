import React from "react";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { I18nProvider } from "../components/i18n-provider";
import { MobileBottomNavigation } from "../components/mobile-bottom-navigation";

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

describe("MobileBottomNavigation", () => {
  beforeEach(() => {
    localStorage.clear();
    localStorage.setItem("lang", "en");
  });

  it("shows the active route and all supported add actions", async () => {
    const user = userEvent.setup();
    render(
      <I18nProvider>
        <MobileBottomNavigation pathname="/transactions" />
      </I18nProvider>,
    );

    expect(screen.getByRole("navigation", { name: /mobile navigation/i })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: /^transactions$/i })).toHaveAttribute("aria-current", "page");

    await user.click(screen.getByRole("button", { name: /^add$/i }));

    expect(screen.getByRole("dialog", { name: /add data/i })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: /add transaction/i })).toHaveAttribute(
      "href",
      "/transactions/new",
    );
    expect(screen.getByRole("link", { name: /scan receipt/i })).toHaveAttribute("href", "/tools/receipt-ocr");
    expect(screen.getByRole("link", { name: /import ic pdf/i })).toHaveAttribute(
      "href",
      "/tools/import-pdf/start",
    );
  });

  it("exposes secondary destinations through More and dismisses with Escape", async () => {
    const user = userEvent.setup();
    render(
      <I18nProvider>
        <MobileBottomNavigation pathname="/accounts" />
      </I18nProvider>,
    );

    await user.click(screen.getByRole("button", { name: /^more$/i }));

    const dialog = screen.getByRole("dialog", { name: /^more$/i });
    for (const label of ["Accounts", "Budgets", "Inbox", "Bank Integration", "Settings"]) {
      expect(screen.getByRole("link", { name: label })).toBeInTheDocument();
    }
    expect(screen.queryByRole("link", { name: "Tools" })).not.toBeInTheDocument();
    expect(dialog).toBeInTheDocument();

    await user.keyboard("{Escape}");
    await waitFor(() => expect(screen.queryByRole("dialog", { name: /^more$/i })).not.toBeInTheDocument());
  });

  it("clears the open sheet when pathname changes so returning to the previous route does not reopen it", async () => {
    const user = userEvent.setup();
    const { rerender } = render(
      <I18nProvider>
        <MobileBottomNavigation pathname="/dashboard" />
      </I18nProvider>,
    );

    await user.click(screen.getByRole("button", { name: /^more$/i }));
    expect(screen.getByRole("dialog", { name: /^more$/i })).toBeInTheDocument();

    rerender(
      <I18nProvider>
        <MobileBottomNavigation pathname="/accounts" />
      </I18nProvider>,
    );
    await waitFor(() => expect(screen.queryByRole("dialog", { name: /^more$/i })).not.toBeInTheDocument());

    rerender(
      <I18nProvider>
        <MobileBottomNavigation pathname="/dashboard" />
      </I18nProvider>,
    );
    expect(screen.queryByRole("dialog", { name: /^more$/i })).not.toBeInTheDocument();
  });
});
