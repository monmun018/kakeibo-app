import React from "react";
import { render, screen, waitFor } from "@testing-library/react";
import { renderToString } from "react-dom/server";
import { beforeEach, describe, expect, it } from "vitest";
import { I18nProvider } from "../components/i18n-provider";
import { NotificationBell } from "../components/notification-center/NotificationBell";
import { NotificationCenterProvider } from "../components/notification-center/notification-center-provider";

describe("hydration-safe browser preferences", () => {
  beforeEach(() => {
    localStorage.clear();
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
