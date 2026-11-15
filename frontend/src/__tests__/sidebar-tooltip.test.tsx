import { readFileSync } from "node:fs";
import { join } from "node:path";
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
  it("centers collapsed icons without overflowing the sidebar grid", () => {
    const style = document.createElement("style");
    style.textContent = readFileSync(join(process.cwd(), "src/app/desktop.css"), "utf8");
    document.head.append(style);
    try {
      render(
        <QueryProvider>
          <I18nProvider>
            <AppShell device="desktop" initialSidebarCollapsed>
              <div />
            </AppShell>
          </I18nProvider>
        </QueryProvider>,
      );
      for (const name of ["Settings", "Accounts"]) {
        const link = screen.getByRole("link", { name });
        const computed = getComputedStyle(link);
        expect(computed.gap).toBe("0px");
        expect(computed.paddingInline).toBe("0px");
        expect(computed.justifyContent).toBe("center");
      }
    } finally {
      style.remove();
    }
  });
});
