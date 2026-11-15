import { readFileSync } from "node:fs";
import { join } from "node:path";
import { act, fireEvent, render, screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import { AppShell } from "../components/app-shell";
import { I18nProvider } from "../components/i18n-provider";
import { QueryProvider } from "../components/query-provider";
import { useCollapsedTooltip } from "../components/shell/desktop/use-collapsed-tooltip";

function TooltipFixture() {
  const tooltip = useCollapsedTooltip(true, "Example");
  return (
    <>
      <button {...tooltip.props}>Example</button>
      {tooltip.content}
    </>
  );
}

describe("collapsed sidebar labels", () => {
  it("subscribes only while a tooltip is open and cleans up on close and unmount", () => {
    const add = vi.spyOn(window, "addEventListener");
    const remove = vi.spyOn(window, "removeEventListener");
    try {
      const { unmount } = render(<TooltipFixture />);
      const subscriptions = () => add.mock.calls.filter(([type]) => type === "scroll");
      expect(subscriptions()).toHaveLength(0);
      const trigger = screen.getByRole("button", { name: "Example" });
      fireEvent.mouseEnter(trigger);
      expect(subscriptions()).toHaveLength(1);
      const firstHandler = subscriptions()[0][1];
      fireEvent.mouseLeave(trigger);
      expect(remove).toHaveBeenCalledWith("scroll", firstHandler, true);
      fireEvent.mouseEnter(trigger);
      const secondHandler = subscriptions()[1][1];
      unmount();
      expect(remove).toHaveBeenCalledWith("scroll", secondHandler, true);
    } finally {
      add.mockRestore();
      remove.mockRestore();
    }
  });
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
    expect(screen.queryByRole("tooltip", { name: "Settings" })).not.toBeInTheDocument();
    act(() => settings.focus());
    expect(screen.getByRole("tooltip", { name: "Settings" })).toBeInTheDocument();
    fireEvent.mouseEnter(settings);
    fireEvent.mouseLeave(settings);
    expect(screen.getByRole("tooltip", { name: "Settings" })).toBeInTheDocument();
    act(() => settings.blur());
    expect(screen.queryByRole("tooltip", { name: "Settings" })).not.toBeInTheDocument();
  });
  it("dismisses stale labels on scroll, Escape and sidebar expansion", () => {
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
    fireEvent.mouseEnter(settings);
    expect(screen.getByRole("tooltip", { name: "Settings" })).toBeInTheDocument();
    fireEvent.scroll(window);
    expect(screen.queryByRole("tooltip", { name: "Settings" })).not.toBeInTheDocument();
    fireEvent.mouseLeave(settings);
    fireEvent.mouseEnter(settings);
    fireEvent.keyDown(window, { key: "Escape" });
    expect(screen.queryByRole("tooltip", { name: "Settings" })).not.toBeInTheDocument();
    fireEvent.mouseLeave(settings);
    fireEvent.mouseEnter(settings);
    fireEvent.click(screen.getByRole("button", { name: "Expand sidebar" }));
    fireEvent.click(screen.getByRole("button", { name: "Collapse sidebar" }));
    expect(screen.queryByRole("tooltip", { name: "Settings" })).not.toBeInTheDocument();
  });
  it("uses consistent tooltips for notifications and logout", () => {
    render(
      <QueryProvider>
        <I18nProvider>
          <AppShell device="desktop" initialSidebarCollapsed>
            <div />
          </AppShell>
        </I18nProvider>
      </QueryProvider>,
    );
    for (const name of ["Notifications", "Logout"]) {
      const button = screen.getByRole("button", { name });
      expect(button).not.toHaveAttribute("title");
      fireEvent.mouseEnter(button);
      expect(screen.getByRole("tooltip", { name })).toBeInTheDocument();
      fireEvent.mouseLeave(button);
    }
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
      const logout = screen.getByRole("button", { name: "Logout" });
      expect(logout).toHaveClass("app-sidebar-link", "app-sidebar-link-danger", "app-sidebar-link-collapsed");
      const logoutComputed = getComputedStyle(logout);
      expect(logoutComputed.gap).toBe("0px");
      expect(logoutComputed.paddingInline).toBe("0px");
      expect(logoutComputed.justifyContent).toBe("center");
    } finally {
      style.remove();
    }
  });

  it("aligns expanded logout button and notification bell with sidebar navigation items", () => {
    const style = document.createElement("style");
    style.textContent = readFileSync(join(process.cwd(), "src/app/desktop.css"), "utf8");
    document.head.append(style);
    try {
      render(
        <QueryProvider>
          <I18nProvider>
            <AppShell device="desktop" initialSidebarCollapsed={false}>
              <div />
            </AppShell>
          </I18nProvider>
        </QueryProvider>,
      );
      const settings = screen.getByRole("link", { name: "Settings" });
      const logout = screen.getByRole("button", { name: "Logout" });
      const notifications = screen.getByRole("button", { name: /notifications/i });

      expect(settings).toHaveClass("app-sidebar-link");
      expect(logout).toHaveClass("app-sidebar-link", "app-sidebar-link-danger");
      expect(logout).not.toHaveClass("app-sidebar-link-collapsed");

      const settingsComputed = getComputedStyle(settings);
      const logoutComputed = getComputedStyle(logout);
      expect(logoutComputed.paddingInline).toBe(settingsComputed.paddingInline);
      expect(logoutComputed.gap).toBe(settingsComputed.gap);
      expect(logoutComputed.borderRadius).toBe(settingsComputed.borderRadius);
      expect(logoutComputed.fontSize).toBe(settingsComputed.fontSize);

      expect(logout.querySelector("svg")).toHaveClass("h-[18px]", "w-[18px]");
      expect(notifications).toHaveClass("rounded-[14px]", "px-4", "gap-3");
      expect(notifications.querySelector(".h-6.w-6")).not.toBeNull();
    } finally {
      style.remove();
    }
  });

  it("keeps form element font reset inside @layer base so component and utility font rules apply", () => {
    const globalsCss = readFileSync(join(process.cwd(), "src/app/globals.css"), "utf8");
    const layerBaseBlock = globalsCss.match(/@layer base\s*\{[\s\S]*?\n\}/)?.[0] ?? "";
    expect(layerBaseBlock).toMatch(/button,\s*input,\s*textarea,\s*select\s*\{\s*font:\s*inherit;/);
  });
});
