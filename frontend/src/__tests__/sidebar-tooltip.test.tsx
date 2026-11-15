import { fireEvent, render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { AppShell } from "../components/app-shell";
import { I18nProvider } from "../components/i18n-provider";
import { QueryProvider } from "../components/query-provider";

describe("collapsed sidebar labels", () => {
  it("shows the settings label beside the icon on hover and keyboard focus", () => {
    render(
      <QueryProvider>
        <I18nProvider>
          <AppShell device="desktop" initialSidebarCollapsed>
            <div />
          </AppShell>
        </I18nProvider>
      </QueryProvider>,
    );
    const settings = screen.getByRole("link", { name: "Settings" });
    expect(settings).not.toHaveAttribute("title");
    fireEvent.mouseEnter(settings);
    expect(screen.getByRole("tooltip", { name: "Settings" })).toBeInTheDocument();
    fireEvent.mouseLeave(settings);
    fireEvent.focus(settings);
    expect(screen.getByRole("tooltip", { name: "Settings" })).toBeInTheDocument();
    fireEvent.blur(settings);
    expect(screen.queryByRole("tooltip", { name: "Settings" })).not.toBeInTheDocument();
  });
});
