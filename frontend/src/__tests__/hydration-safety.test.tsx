import React from "react";
import { render } from "@testing-library/react";
import { renderToString } from "react-dom/server";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { I18nProvider } from "../components/i18n-provider";
import { NotificationBell } from "../components/notification-center/NotificationBell";
import { NotificationCenterProvider } from "../components/notification-center/notification-center-provider";
import { QueryProvider } from "../components/query-provider";

describe("hydration-safe browser preferences", () => {
  beforeEach(() => {
    localStorage.clear();
  });

  it("never reads or writes legacy notification localStorage", () => {
    const getItemSpy = vi.spyOn(Storage.prototype, "getItem");
    const setItemSpy = vi.spyOn(Storage.prototype, "setItem");

    const serverMarkup = renderToString(
      <QueryProvider>
        <I18nProvider>
          <NotificationCenterProvider>
            <NotificationBell />
          </NotificationCenterProvider>
        </I18nProvider>
      </QueryProvider>,
    );
    expect(serverMarkup).not.toContain('data-testid="notification-unread-badge"');

    render(
      <QueryProvider>
        <I18nProvider>
          <NotificationCenterProvider>
            <NotificationBell />
          </NotificationCenterProvider>
        </I18nProvider>
      </QueryProvider>,
    );

    expect(getItemSpy).not.toHaveBeenCalledWith("kakeibo_in_app_notifications");
    expect(setItemSpy).not.toHaveBeenCalledWith("kakeibo_in_app_notifications", expect.anything());
  });
});
