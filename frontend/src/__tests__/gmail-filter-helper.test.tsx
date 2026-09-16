import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";

const notificationMock = vi.hoisted(() => ({
  success: vi.fn(),
  error: vi.fn(),
}));

const t = (key: string) => key;

vi.mock("../components/i18n-provider", () => ({ useI18n: () => ({ t }) }));
vi.mock("../components/notification-provider", () => ({
  useNotification: () => notificationMock,
}));

import { GmailFilterHelper } from "../features/mail-import/GmailFilterHelper";

describe("GmailFilterHelper", () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it("renders collapsed by default and expands on click", async () => {
    render(<GmailFilterHelper defaultExpanded={false} />);

    const toggleButton = screen.getByRole("button", {
      name: /mailImport\.onboarding\.filterHelpTitle/i,
    });
    expect(toggleButton).toHaveAttribute("aria-expanded", "false");
    expect(screen.queryByText("no-reply@mercari.jp")).not.toBeInTheDocument();

    await userEvent.click(toggleButton);

    expect(toggleButton).toHaveAttribute("aria-expanded", "true");
    expect(screen.getByText("no-reply@mercari.jp")).toBeInTheDocument();
  });

  it("renders expanded by default when defaultExpanded is true and copies From address", async () => {
    const writeText = vi.fn().mockResolvedValue(undefined);
    Object.assign(navigator, { clipboard: { writeText } });

    render(<GmailFilterHelper defaultExpanded={true} />);

    expect(screen.getByText("no-reply@mercari.jp")).toBeInTheDocument();

    const copyButtons = screen.getAllByRole("button", { name: "mailImport.onboarding.copy" });
    expect(copyButtons.length).toBe(3);

    // Click first copy button (From address)
    await userEvent.click(copyButtons[0]);

    expect(writeText).toHaveBeenCalledWith("no-reply@mercari.jp");
    expect(notificationMock.success).toHaveBeenCalledWith("mailImport.onboarding.filterCopied");
  });

  it("falls back to document copy when the Clipboard API is unavailable", async () => {
    Object.defineProperty(navigator, "clipboard", { configurable: true, value: undefined });
    const execCommand = vi.fn().mockReturnValue(true);
    Object.defineProperty(document, "execCommand", { configurable: true, value: execCommand });

    render(<GmailFilterHelper defaultExpanded={true} />);
    await userEvent.click(screen.getAllByRole("button", { name: "mailImport.onboarding.copy" })[0]);

    expect(execCommand).toHaveBeenCalledWith("copy");
    expect(notificationMock.success).toHaveBeenCalledWith("mailImport.onboarding.filterCopied");
  });
});
