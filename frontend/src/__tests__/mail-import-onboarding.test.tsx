import { act, render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";

const api = vi.hoisted(() => ({
  getConnection: vi.fn(),
  createConnection: vi.fn(),
  checkVerification: vi.fn(),
  openVerification: vi.fn(),
  setupComplete: vi.fn(),
  rotateConnection: vi.fn(),
  createRun: vi.fn(),
  getRun: vi.fn(),
  mailImportErrorMessage: vi.fn(() => "mailImport.errors.connection"),
}));
const t = (key: string, params?: Record<string, number>) =>
  key === "mailImport.queue.selectPage" ? `Chọn tất cả ${params?.count} mục trên trang này` : key;

vi.mock("../features/mail-import/api", () => api);
vi.mock("../components/i18n-provider", () => ({ useI18n: () => ({ t }) }));
vi.mock("../components/notification-provider", () => ({
  useNotification: () => ({ success: vi.fn() }),
}));

import { MailImportOnboarding } from "../features/mail-import/MailImportOnboarding";
import { MailImportRunPanel } from "../features/mail-import/MailImportRunPanel";

describe("Mail import onboarding and runs", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    api.getConnection.mockResolvedValue({
      connectionId: "connection-1",
      forwardingAddress: "kakeibo+abc@example.test",
      status: "VERIFICATION_READY",
    });
    api.openVerification.mockResolvedValue({
      redirectPath: "/api/mail-import/verification/a/redirect",
    });
    api.createRun.mockResolvedValue({ runId: "run-1", reused: false });
    api.getRun.mockResolvedValue({
      id: "run-1",
      range: "2w",
      status: "QUEUED",
      attemptCount: 0,
      createdAt: "",
      updatedAt: "",
    });
  });

  it("copies the forwarding address to clipboard from quick bar", async () => {
    const writeText = vi.fn().mockResolvedValue(undefined);
    Object.assign(navigator, { clipboard: { writeText } });
    render(<MailImportOnboarding />);
    const copyButton = await screen.findByRole("button", { name: "mailImport.onboarding.copy" });
    await userEvent.click(copyButton);
    expect(writeText).toHaveBeenCalledWith("kakeibo+abc@example.test");
  });

  it("uses the BFF redirect path after verification in settings dialog", async () => {
    const assign = vi.fn();
    Object.defineProperty(window, "location", { configurable: true, value: { assign } });
    api.checkVerification.mockResolvedValue({
      sessionId: "verification-session-1",
      status: "VERIFICATION_READY",
      ready: true,
    });
    render(<MailImportOnboarding />);

    // Open connection settings dialog
    await userEvent.click(await screen.findByRole("button", { name: "mailImport.onboarding.settings" }));

    await userEvent.click(
      await screen.findByRole("button", { name: "mailImport.onboarding.checkVerification" }),
    );
    await userEvent.click(
      await screen.findByRole("button", { name: "mailImport.onboarding.openVerification" }),
    );
    await waitFor(() => expect(api.openVerification).toHaveBeenCalledWith("verification-session-1"));
    expect(assign).toHaveBeenCalledWith("/api/mail-import/verification/a/redirect");
  });

  it("rotates forwarding address with confirmation dialog", async () => {
    api.rotateConnection.mockResolvedValue({
      connectionId: "connection-1",
      forwardingAddress: "kakeibo+xyz@example.test",
      status: "ADDRESS_ISSUED",
    });
    render(<MailImportOnboarding />);

    // Open settings dialog
    await userEvent.click(await screen.findByRole("button", { name: "mailImport.onboarding.settings" }));

    // Click rotate address
    await userEvent.click(await screen.findByRole("button", { name: "mailImport.onboarding.rotate" }));

    // Confirmation dialog appears
    expect(await screen.findByText("mailImport.onboarding.rotateConfirmTitle")).toBeInTheDocument();

    // Confirm rotate
    await userEvent.click(screen.getByRole("button", { name: "mailImport.onboarding.rotateConfirmAction" }));

    await waitFor(() => expect(api.rotateConnection).toHaveBeenCalled());
  });

  it("keeps setup completion available after the verification redirect reload", async () => {
    api.getConnection.mockResolvedValue({
      connectionId: "connection-1",
      forwardingAddress: "kakeibo+abc@example.test",
      status: "VERIFICATION_OPENED",
    });
    render(<MailImportOnboarding />);

    // Open settings
    await userEvent.click(await screen.findByRole("button", { name: "mailImport.onboarding.settings" }));

    expect(await screen.findByRole("button", { name: "mailImport.onboarding.completeSetup" })).toBeEnabled();
  });

  it("starts every import with the two-week range", async () => {
    api.getConnection.mockResolvedValue({
      connectionId: "connection-1",
      forwardingAddress: "kakeibo+abc@example.test",
      status: "SETUP_READY",
    });
    render(<MailImportOnboarding />);
    await userEvent.click(await screen.findByRole("button", { name: "mailImport.onboarding.startRun" }));
    expect(api.createRun).toHaveBeenCalledWith("2w");
  });

  it("only enables start import after setup is ready", async () => {
    api.getConnection.mockResolvedValue({
      connectionId: "connection-1",
      forwardingAddress: "kakeibo+abc@example.test",
      status: "ADDRESS_ISSUED",
    });
    const { unmount } = render(<MailImportOnboarding />);
    expect(await screen.findByRole("button", { name: "mailImport.onboarding.startRun" })).toBeDisabled();
    expect(screen.getByText("mailImport.onboarding.runUnavailable")).toBeInTheDocument();

    unmount();
    api.getConnection.mockResolvedValue({
      connectionId: "connection-1",
      forwardingAddress: "kakeibo+abc@example.test",
      status: "SETUP_READY",
    });
    render(<MailImportOnboarding />);
    await userEvent.click(await screen.findByRole("button", { name: "mailImport.onboarding.startRun" }));
    expect(api.createRun).toHaveBeenCalledWith("2w");
  });

  it("polls quickly first, slows down, and clears its timer on unmount", async () => {
    vi.useFakeTimers();
    const clearSpy = vi.spyOn(window, "clearTimeout");
    const { unmount } = render(<MailImportRunPanel runId="run-1" />);
    await act(async () => {
      await vi.advanceTimersByTimeAsync(2_000);
    });
    expect(api.getRun).toHaveBeenCalledTimes(2);
    await act(async () => {
      await vi.advanceTimersByTimeAsync(5_000);
    });
    expect(api.getRun).toHaveBeenCalledTimes(3);
    unmount();
    expect(clearSpy).toHaveBeenCalled();
    vi.useRealTimers();
  });

  it.each(["SUCCEEDED", "PARTIAL", "FAILED_PERMANENT", "TIMED_OUT"])(
    "stops polling for terminal status %s",
    async (status) => {
      vi.useFakeTimers();
      api.getRun.mockResolvedValue({
        id: "run-1",
        range: "2w",
        status,
        attemptCount: 1,
        createdAt: "",
        updatedAt: "",
      });
      render(<MailImportRunPanel runId="run-1" />);
      await act(async () => {
        await vi.runAllTimersAsync();
      });
      expect(api.getRun).toHaveBeenCalledTimes(1);
      vi.useRealTimers();
    },
  );
});
