import React from "react";
import { render, screen, waitFor } from "@testing-library/react";
import { renderToString } from "react-dom/server";
import { beforeEach, describe, expect, it } from "vitest";
import { I18nProvider } from "../components/i18n-provider";
import { NotificationBell } from "../components/notification-center/NotificationBell";
import { NotificationCenterProvider } from "../components/notification-center/notification-center-provider";
import { ViewModeToggle } from "../components/view-mode-toggle";
import { useViewMode, ViewModeProvider } from "../hooks/use-view-mode";

function ViewModeProbe() {
  const { mode } = useViewMode();
  return (
    <div data-testid="view-mode-probe" data-mode={mode}>
      <ViewModeToggle />
    </div>
  );
}

describe("hydration-safe browser preferences", () => {
  beforeEach(() => {
    localStorage.clear();
    document.cookie = "kakeibo_view_mode=; Max-Age=0; path=/";
    Object.defineProperty(window, "innerWidth", { configurable: true, value: 500 });
  });

  it("keeps the view-mode server snapshot stable before applying the mobile cookie", async () => {
    document.cookie = "kakeibo_view_mode=mobile; path=/";

    const serverMarkup = renderToString(
      <ViewModeProvider>
        <ViewModeProbe />
      </ViewModeProvider>,
    );
    expect(serverMarkup).toContain('data-mode="desktop"');

    render(
      <ViewModeProvider>
        <ViewModeProbe />
      </ViewModeProvider>,
    );

    await waitFor(() => {
      expect(screen.getByTestId("view-mode-probe")).toHaveAttribute("data-mode", "mobile");
    });
  });

  it("keeps the notification server snapshot stable before loading local storage", async () => {
    localStorage.setItem("kakeibo_in_app_notifications", "[]");

    const serverMarkup = renderToString(
      <I18nProvider>
        <NotificationCenterProvider>
          <NotificationBell />
        </NotificationCenterProvider>
      </I18nProvider>,
    );
    expect(serverMarkup).toContain('data-testid="notification-unread-badge"');

    render(
      <I18nProvider>
        <NotificationCenterProvider>
          <NotificationBell />
        </NotificationCenterProvider>
      </I18nProvider>,
    );

    await waitFor(() => {
      expect(screen.queryByTestId("notification-unread-badge")).not.toBeInTheDocument();
    });
  });
});
