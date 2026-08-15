import { act, render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";

const api = vi.hoisted(() => ({
  getConnection: vi.fn(),
  checkVerification: vi.fn(),
  openVerification: vi.fn(),
  setupComplete: vi.fn(),
  rotateConnection: vi.fn(),
  createRun: vi.fn(),
  getRun: vi.fn(),
  mailImportErrorMessage: vi.fn(() => "mailImport.errors.connection"),
}));

const notificationMock = vi.hoisted(() => ({
  success: vi.fn(),
  error: vi.fn(),
}));

const t = (key: string, params?: Record<string, number>) =>
  key === "mailImport.queue.selectPage" ? `Chọn tất cả ${params?.count} mục trên trang này` : key;

vi.mock("../features/mail-import/api", () => api);
vi.mock("../components/i18n-provider", () => ({ useI18n: () => ({ t }) }));
vi.mock("../components/notification-provider", () => ({
  useNotification: () => notificationMock,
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

  it("copies the forwarding address to clipboard from quick bar and reports success", async () => {
    const writeText = vi.fn().mockResolvedValue(undefined);
    Object.assign(navigator, { clipboard: { writeText } });
    api.getConnection.mockResolvedValue({
      connectionId: "connection-1",
      forwardingAddress: "kakeibo+abc@example.test",
      status: "SETUP_READY",
    });
    render(<MailImportOnboarding />);
    const copyButton = await screen.findByRole("button", { name: "mailImport.onboarding.copy" });
    await userEvent.click(copyButton);
    expect(writeText).toHaveBeenCalledWith("kakeibo+abc@example.test");
    expect(notificationMock.success).toHaveBeenCalledWith("mailImport.onboarding.copied");
  });

  it("shows error toast and does not report success when clipboard copy fails", async () => {
    const writeText = vi.fn().mockRejectedValue(new Error("Permission denied"));
    Object.assign(navigator, { clipboard: { writeText } });
    api.getConnection.mockResolvedValue({
      connectionId: "connection-1",
      forwardingAddress: "kakeibo+abc@example.test",
      status: "SETUP_READY",
    });
    render(<MailImportOnboarding />);
    const copyButton = await screen.findByRole("button", { name: "mailImport.onboarding.copy" });
    await userEvent.click(copyButton);
    expect(writeText).toHaveBeenCalledWith("kakeibo+abc@example.test");
    expect(notificationMock.error).toHaveBeenCalledWith("mailImport.onboarding.copyFailed");
    expect(notificationMock.success).not.toHaveBeenCalledWith("mailImport.onboarding.copied");
  });

  it("renders inline onboarding when connection is ADDRESS_ISSUED and provides feedback on check", async () => {
    api.getConnection.mockResolvedValue({
      connectionId: "connection-1",
      forwardingAddress: "kakeibo+abc@example.test",
      status: "ADDRESS_ISSUED",
    });
    api.checkVerification.mockResolvedValue({
      sessionId: null,
      status: "ADDRESS_ISSUED",
      ready: false,
    });
    render(<MailImportOnboarding />);

    expect(await screen.findByText("mailImport.onboarding.title")).toBeInTheDocument();
    expect(screen.getByText("mailImport.onboarding.stepsTitle")).toBeInTheDocument();

    const checkBtn = screen.getByRole("button", { name: "mailImport.onboarding.checkVerification" });
    await userEvent.click(checkBtn);

    expect(await screen.findByText("mailImport.onboarding.checkNotFound")).toBeInTheDocument();
  });

  it("recovers gracefully on page reload at VERIFICATION_READY without getting stuck", async () => {
    const assign = vi.fn();
    Object.defineProperty(window, "location", { configurable: true, value: { assign } });
    api.getConnection.mockResolvedValue({
      connectionId: "connection-1",
      forwardingAddress: "kakeibo+abc@example.test",
      status: "VERIFICATION_READY",
    });
    api.checkVerification.mockResolvedValue({
      sessionId: "verification-session-1",
      status: "VERIFICATION_READY",
      ready: true,
    });
    render(<MailImportOnboarding />);

    // Because session id was lost on reload, Check verification is rendered so user can regain session
    const checkBtn = await screen.findByRole("button", {
      name: "mailImport.onboarding.checkVerification",
    });
    expect(checkBtn).toBeInTheDocument();

    // User clicks check verification
    await userEvent.click(checkBtn);

    // Open verification is now revealed
    const openBtn = await screen.findByRole("button", {
      name: "mailImport.onboarding.openVerification",
    });
    expect(openBtn).toBeInTheDocument();

    await userEvent.click(openBtn);
    await waitFor(() => expect(api.openVerification).toHaveBeenCalledWith("verification-session-1"));
    expect(assign).toHaveBeenCalledWith("/api/mail-import/verification/a/redirect");
  });

  it("keeps setup completion available after the verification redirect reload", async () => {
    api.getConnection.mockResolvedValue({
      connectionId: "connection-1",
      forwardingAddress: "kakeibo+abc@example.test",
      status: "VERIFICATION_OPENED",
    });
    render(<MailImportOnboarding />);

    const completeBtn = await screen.findByRole("button", {
      name: "mailImport.onboarding.completeSetup",
    });
    expect(completeBtn).toBeEnabled();

    await userEvent.click(completeBtn);
    expect(api.setupComplete).toHaveBeenCalled();
  });

  it("rotates forwarding address with confirmation dialog in onboarding mode", async () => {
    api.getConnection.mockResolvedValue({
      connectionId: "connection-1",
      forwardingAddress: "kakeibo+abc@example.test",
      status: "ADDRESS_ISSUED",
    });
    api.rotateConnection.mockResolvedValue({
      connectionId: "connection-1",
      forwardingAddress: "kakeibo+xyz@example.test",
      status: "ADDRESS_ISSUED",
    });
    render(<MailImportOnboarding />);

    await userEvent.click(await screen.findByRole("button", { name: "mailImport.onboarding.rotate" }));

    expect(await screen.findByText("mailImport.onboarding.rotateConfirmTitle")).toBeInTheDocument();

    await userEvent.click(screen.getByRole("button", { name: "mailImport.onboarding.rotateConfirmAction" }));

    await waitFor(() => expect(api.rotateConnection).toHaveBeenCalled());
    expect(notificationMock.success).toHaveBeenCalledWith("mailImport.onboarding.rotateSuccess");
  });

  it("displays error inside the rotate confirmation dialog when rotateConnection fails in onboarding mode", async () => {
    api.getConnection.mockResolvedValue({
      connectionId: "connection-1",
      forwardingAddress: "kakeibo+abc@example.test",
      status: "ADDRESS_ISSUED",
    });
    api.rotateConnection.mockRejectedValue(new Error("Network failed"));
    render(<MailImportOnboarding />);

    await userEvent.click(await screen.findByRole("button", { name: "mailImport.onboarding.rotate" }));

    expect(await screen.findByText("mailImport.onboarding.rotateConfirmTitle")).toBeInTheDocument();

    await userEvent.click(screen.getByRole("button", { name: "mailImport.onboarding.rotateConfirmAction" }));

    await waitFor(() => expect(api.rotateConnection).toHaveBeenCalled());

    // Error is visible inside the confirmation dialog
    expect(await screen.findByRole("alert")).toHaveTextContent("mailImport.errors.connection");
    expect(screen.getByText("mailImport.onboarding.rotateConfirmTitle")).toBeInTheDocument();

    // Closing the dialog dismisses the modal and clears the error
    await userEvent.click(screen.getByRole("button", { name: "common.cancel" }));
    await waitFor(() =>
      expect(screen.queryByText("mailImport.onboarding.rotateConfirmTitle")).not.toBeInTheDocument(),
    );
  });

  it("displays error inside the rotate confirmation dialog when rotateConnection fails in settings dialog", async () => {
    api.getConnection.mockResolvedValue({
      connectionId: "connection-1",
      forwardingAddress: "kakeibo+abc@example.test",
      status: "SETUP_READY",
    });
    api.rotateConnection.mockRejectedValue(new Error("Network failed"));
    render(<MailImportOnboarding />);

    await userEvent.click(await screen.findByRole("button", { name: "mailImport.onboarding.settings" }));

    await userEvent.click(await screen.findByRole("button", { name: "mailImport.onboarding.rotate" }));

    expect(await screen.findByText("mailImport.onboarding.rotateConfirmTitle")).toBeInTheDocument();

    await userEvent.click(screen.getByRole("button", { name: "mailImport.onboarding.rotateConfirmAction" }));

    await waitFor(() => expect(api.rotateConnection).toHaveBeenCalled());

    expect(await screen.findByRole("alert")).toHaveTextContent("mailImport.errors.connection");
    expect(screen.getByText("mailImport.onboarding.rotateConfirmTitle")).toBeInTheDocument();
  });

  it("switches to compact bar and enables start import when connection is SETUP_READY", async () => {
    api.getConnection.mockResolvedValue({
      connectionId: "connection-1",
      forwardingAddress: "kakeibo+abc@example.test",
      status: "SETUP_READY",
    });
    render(<MailImportOnboarding />);

    expect(await screen.findByRole("button", { name: "mailImport.onboarding.settings" })).toBeInTheDocument();

    const startBtn = screen.getByRole("button", { name: "mailImport.onboarding.startRun" });
    expect(startBtn).toBeEnabled();

    await userEvent.click(startBtn);
    expect(api.createRun).toHaveBeenCalledWith("2w");
  });

  it("opens settings dialog and differentiates SETUP_READY from ACTIVE descriptions", async () => {
    api.getConnection.mockResolvedValue({
      connectionId: "connection-1",
      forwardingAddress: "kakeibo+abc@example.test",
      status: "SETUP_READY",
    });
    const { unmount } = render(<MailImportOnboarding />);

    await userEvent.click(await screen.findByRole("button", { name: "mailImport.onboarding.settings" }));

    expect(await screen.findByText("mailImport.onboarding.setupReadyDescription")).toBeInTheDocument();

    unmount();

    api.getConnection.mockResolvedValue({
      connectionId: "connection-1",
      forwardingAddress: "kakeibo+abc@example.test",
      status: "ACTIVE",
    });
    render(<MailImportOnboarding />);

    await userEvent.click(await screen.findByRole("button", { name: "mailImport.onboarding.settings" }));

    expect(await screen.findByText("mailImport.onboarding.activeDescription")).toBeInTheDocument();
    expect(
      screen.queryByRole("button", { name: "mailImport.onboarding.checkVerification" }),
    ).not.toBeInTheDocument();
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
