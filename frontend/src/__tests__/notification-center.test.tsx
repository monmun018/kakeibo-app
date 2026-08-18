import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import React from "react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { I18nProvider } from "../components/i18n-provider";
import { NotificationBell } from "../components/notification-center/NotificationBell";
import { NotificationCenter } from "../components/notification-center/NotificationCenter";
import {
  NotificationCenterProvider,
  useNotificationCenter,
} from "../components/notification-center/notification-center-provider";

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

function NotificationCenterTestHarness() {
  const { addNotification } = useNotificationCenter();

  return (
    <div>
      <NotificationBell />
      <NotificationCenter />
      <button
        type="button"
        onClick={() =>
          addNotification({
            type: "budget_alert",
            title: "Overspent Food budget",
            message: "You have exceeded 100% of your food budget this month.",
            priority: "high",
          })
        }
      >
        Add Test Alert
      </button>
    </div>
  );
}

describe("Notification Center & Bell", () => {
  beforeEach(() => {
    localStorage.clear();
  });

  it("renders NotificationBell with initial unread badge and toggles NotificationCenter open", async () => {
    const user = userEvent.setup();

    render(
      <I18nProvider>
        <NotificationCenterProvider>
          <NotificationCenterTestHarness />
        </NotificationCenterProvider>
      </I18nProvider>,
    );

    // Initial unread badge is visible
    const badge = screen.getByTestId("notification-unread-badge");
    expect(badge).toBeInTheDocument();
    expect(Number(badge.textContent)).toBeGreaterThan(0);

    // Click bell to open drawer
    const bellButton = screen.getByRole("button", { name: /notifications/i });
    await user.click(bellButton);

    // Drawer is displayed with title and filter tabs
    await waitFor(() => {
      expect(screen.getByRole("heading", { name: /notifications/i })).toBeInTheDocument();
    });

    // Check filter tabs
    expect(screen.getByRole("button", { name: /^all \(/i })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: /^unread \(/i })).toBeInTheDocument();
  });

  it("marks all notifications as read when clicking mark all read", async () => {
    const user = userEvent.setup();

    render(
      <I18nProvider>
        <NotificationCenterProvider>
          <NotificationCenterTestHarness />
        </NotificationCenterProvider>
      </I18nProvider>,
    );

    // Open drawer
    await user.click(screen.getByRole("button", { name: /notifications/i }));

    // Click "Mark all read"
    const markAllButton = screen.getByTitle(/mark all read/i);
    await user.click(markAllButton);

    // Unread count is now 0 (badge disappears)
    await waitFor(() => {
      expect(screen.queryByTestId("notification-unread-badge")).not.toBeInTheDocument();
    });
  });

  it("allows adding and clearing all notifications", async () => {
    const user = userEvent.setup();

    render(
      <I18nProvider>
        <NotificationCenterProvider>
          <NotificationCenterTestHarness />
        </NotificationCenterProvider>
      </I18nProvider>,
    );

    // Add new alert
    await user.click(screen.getByRole("button", { name: "Add Test Alert" }));

    // Open drawer
    await user.click(screen.getByRole("button", { name: /notifications/i }));

    // Verify added notification exists
    await waitFor(() => {
      expect(screen.getByText("Overspent Food budget")).toBeInTheDocument();
    });

    // Clear all notifications
    const clearAllButton = screen.getByTitle(/clear all/i);
    await user.click(clearAllButton);

    // Verify empty state is shown
    await waitFor(() => {
      expect(screen.getByText(/no notifications/i)).toBeInTheDocument();
    });
  });
});
