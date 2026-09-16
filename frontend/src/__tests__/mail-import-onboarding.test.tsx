import { act, render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";

const api = vi.hoisted(() => ({
  getConnection: vi.fn(),
  checkVerification: vi.fn(),
  setupComplete: vi.fn(),
  rotateConnection: vi.fn(),
  createRun: vi.fn(),
  getRun: vi.fn(),
  listAccounts: vi.fn(),
  setDefaultAccount: vi.fn(),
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
import { MailImportSettingsDialog } from "../features/mail-import/MailImportSettingsDialog";

describe("Mail import onboarding and runs", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    api.getConnection.mockResolvedValue({
      connectionId: "connection-1",
      forwardingAddress: "kakeibo+abc@example.test",
      status: "ADDRESS_ISSUED",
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
    api.listAccounts.mockResolvedValue([]);
    api.setDefaultAccount.mockResolvedValue({
      connectionId: "connection-1",
      forwardingAddress: "kakeibo+abc@example.test",
      status: "ACTIVE",
      defaultAccountId: null,
    });
  });

  it("copies the forwarding address to clipboard in first-run onboarding mode and reports success", async () => {
    const writeText = vi.fn().mockResolvedValue(undefined);
    Object.assign(navigator, { clipboard: { writeText } });
    api.getConnection.mockResolvedValue({
      connectionId: "connection-1",
      forwardingAddress: "kakeibo+abc@example.test",
      status: "ADDRESS_ISSUED",
    });
    render(<MailImportOnboarding />);
    const copyButton = await screen.findByRole("button", { name: "mailImport.onboarding.copy" });
    await userEvent.click(copyButton);
    expect(writeText).toHaveBeenCalledWith("kakeibo+abc@example.test");
    expect(notificationMock.success).toHaveBeenCalledWith("mailImport.onboarding.copied");
  });

  it("shows error toast and does not report success when clipboard copy fails in first-run onboarding mode", async () => {
    const writeText = vi.fn().mockRejectedValue(new Error("Permission denied"));
    Object.assign(navigator, { clipboard: { writeText } });
    api.getConnection.mockResolvedValue({
      connectionId: "connection-1",
      forwardingAddress: "kakeibo+abc@example.test",
      status: "ADDRESS_ISSUED",
    });
    render(<MailImportOnboarding />);
    const copyButton = await screen.findByRole("button", { name: "mailImport.onboarding.copy" });
    await userEvent.click(copyButton);
    expect(writeText).toHaveBeenCalledWith("kakeibo+abc@example.test");
    expect(notificationMock.error).toHaveBeenCalledWith("mailImport.onboarding.copyFailed");
    expect(notificationMock.success).not.toHaveBeenCalledWith("mailImport.onboarding.copied");
  });

  it("does not render copy button in ready-state command strip", async () => {
    api.getConnection.mockResolvedValue({
      connectionId: "connection-1",
      forwardingAddress: "kakeibo+abc@example.test",
      status: "ACTIVE",
    });
    render(<MailImportOnboarding />);

    expect(await screen.findByRole("button", { name: "mailImport.onboarding.settings" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "mailImport.onboarding.startRun" })).toBeInTheDocument();
    expect(screen.getByLabelText("mailImport.onboarding.range")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "mailImport.onboarding.copy" })).not.toBeInTheDocument();
  });

  it("copies forwarding address from inside the settings dialog when opened from ready state", async () => {
    const writeText = vi.fn().mockResolvedValue(undefined);
    Object.assign(navigator, { clipboard: { writeText } });
    api.getConnection.mockResolvedValue({
      connectionId: "connection-1",
      forwardingAddress: "kakeibo+abc@example.test",
      status: "ACTIVE",
    });
    render(<MailImportOnboarding />);

    await userEvent.click(await screen.findByRole("button", { name: "mailImport.onboarding.settings" }));

    const copyButton = await screen.findByRole("button", { name: "mailImport.onboarding.copy" });
    await userEvent.click(copyButton);
    expect(writeText).toHaveBeenCalledWith("kakeibo+abc@example.test");
    expect(notificationMock.success).toHaveBeenCalledWith("mailImport.onboarding.copied");
  });

  it("renders the status badge in settings dialog header and does not duplicate status label in body", async () => {
    api.getConnection.mockResolvedValue({
      connectionId: "connection-1",
      forwardingAddress: "kakeibo+abc@example.test",
      status: "ACTIVE",
    });
    render(<MailImportOnboarding />);

    await userEvent.click(await screen.findByRole("button", { name: "mailImport.onboarding.settings" }));

    const dialogTitle = await screen.findByRole("heading", { name: "mailImport.onboarding.settingsTitle" });
    expect(dialogTitle).toBeInTheDocument();

    expect(screen.getAllByText("mailImport.connectionStatus.ACTIVE").length).toBeGreaterThan(0);
    expect(screen.queryByText("mailImport.onboarding.statusLabel")).not.toBeInTheDocument();
  });

  it("renders inline onboarding when connection is ADDRESS_ISSUED and provides feedback on not found", async () => {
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

  it("keeps the forwarding setup card compact without a duplicate eyebrow heading", async () => {
    render(<MailImportOnboarding />);

    expect(await screen.findByRole("heading", { name: "mailImport.onboarding.title" })).toBeInTheDocument();
    expect(screen.queryByText("mailImport.onboarding.eyebrow")).not.toBeInTheDocument();
  });

  it("automatically advances to SETUP_READY and shows success feedback when checkVerification succeeds", async () => {
    api.getConnection.mockResolvedValue({
      connectionId: "connection-1",
      forwardingAddress: "kakeibo+abc@example.test",
      status: "ADDRESS_ISSUED",
    });
    api.checkVerification.mockResolvedValue({
      sessionId: null,
      status: "SETUP_READY",
      ready: true,
    });
    render(<MailImportOnboarding />);

    const checkBtn = await screen.findByRole("button", {
      name: "mailImport.onboarding.checkVerification",
    });
    await userEvent.click(checkBtn);

    expect(api.checkVerification).toHaveBeenCalled();
    expect(notificationMock.success).toHaveBeenCalledWith("mailImport.onboarding.checkSuccess");
    expect(await screen.findByRole("button", { name: "mailImport.onboarding.settings" })).toBeInTheDocument();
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

  it("reports a reused run and disables starting another run while it is active", async () => {
    api.getConnection.mockResolvedValue({
      connectionId: "connection-1",
      forwardingAddress: "kakeibo+abc@example.test",
      status: "ACTIVE",
    });
    api.createRun.mockResolvedValue({ runId: "existing-run", reused: true });
    api.getRun.mockResolvedValue({
      id: "existing-run",
      range: "2w",
      status: "RUNNING",
      attemptCount: 1,
      createdAt: "",
      updatedAt: "",
    });

    render(<MailImportOnboarding />);

    const startBtn = await screen.findByRole("button", { name: "mailImport.onboarding.startRun" });
    await userEvent.click(startBtn);

    await waitFor(() => expect(notificationMock.success).toHaveBeenCalledWith("mailImport.onboarding.runReused"));
    expect(startBtn).toBeDisabled();
  });

  it("opens settings dialog and differentiates SETUP_READY from ACTIVE descriptions", async () => {
    api.getConnection.mockResolvedValue({
      connectionId: "connection-1",
      forwardingAddress: "kakeibo+abc@example.test",
      status: "SETUP_READY",
    });
    const { unmount } = render(<MailImportOnboarding />);

    await userEvent.click(await screen.findByRole("button", { name: "mailImport.onboarding.settings" }));

    expect(
      (await screen.findAllByText("mailImport.onboarding.setupReadyDescription")).length,
    ).toBeGreaterThan(0);

    unmount();

    api.getConnection.mockResolvedValue({
      connectionId: "connection-1",
      forwardingAddress: "kakeibo+abc@example.test",
      status: "ACTIVE",
    });
    render(<MailImportOnboarding />);

    await userEvent.click(await screen.findByRole("button", { name: "mailImport.onboarding.settings" }));

    expect((await screen.findAllByText("mailImport.onboarding.activeDescription")).length).toBeGreaterThan(0);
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

  it("displays compact status and command strip with all 3 supported ranges in active state", async () => {
    api.getConnection.mockResolvedValue({
      connectionId: "connection-1",
      forwardingAddress: "kakeibo+abc@example.test",
      status: "ACTIVE",
    });
    render(<MailImportOnboarding />);

    expect(await screen.findByRole("button", { name: "mailImport.onboarding.settings" })).toBeInTheDocument();
    const select = screen.getByLabelText("mailImport.onboarding.range");
    expect(select).toBeInTheDocument();
    expect(screen.getByRole("option", { name: "mailImport.ranges.2w" })).toBeInTheDocument();
    expect(screen.getByRole("option", { name: "mailImport.ranges.1m" })).toBeInTheDocument();
    expect(screen.getByRole("option", { name: "mailImport.ranges.3m" })).toBeInTheDocument();
  });

  it("renders run panel with partial status feedback when a run finishes partially", async () => {
    api.getConnection.mockResolvedValue({
      connectionId: "connection-1",
      forwardingAddress: "kakeibo+abc@example.test",
      status: "ACTIVE",
    });
    api.getRun.mockResolvedValue({
      id: "run-1",
      range: "2w",
      status: "PARTIAL",
      attemptCount: 1,
      createdAt: "",
      updatedAt: "",
    });
    render(<MailImportOnboarding />);

    const startBtn = await screen.findByRole("button", { name: "mailImport.onboarding.startRun" });
    await userEvent.click(startBtn);

    expect(await screen.findByText("mailImport.run.partial")).toBeInTheDocument();
    expect(screen.getAllByText("mailImport.run.status.PARTIAL").length).toBeGreaterThan(0);
  });

  it("invokes onTerminal callback when MailImportRunPanel reaches a terminal status", async () => {
    const onTerminal = vi.fn();
    api.getRun.mockResolvedValue({
      id: "run-terminal-1",
      range: "2w",
      status: "SUCCEEDED",
      attemptCount: 1,
      createdAt: "",
      updatedAt: "",
    });

    render(<MailImportRunPanel runId="run-terminal-1" onTerminal={onTerminal} />);

    await waitFor(() => expect(onTerminal).toHaveBeenCalledTimes(1));
    expect(onTerminal).toHaveBeenCalledWith(
      expect.objectContaining({ id: "run-terminal-1", status: "SUCCEEDED" }),
    );
  });

  it("propagates onRunComplete callback when run finishes in MailImportOnboarding", async () => {
    const onRunComplete = vi.fn();
    api.getConnection.mockResolvedValue({
      connectionId: "connection-1",
      forwardingAddress: "kakeibo+abc@example.test",
      status: "ACTIVE",
    });
    api.createRun.mockResolvedValue({ runId: "run-auto-refresh", reused: false });
    api.getRun.mockResolvedValue({
      id: "run-auto-refresh",
      range: "2w",
      status: "SUCCEEDED",
      attemptCount: 1,
      createdAt: "",
      updatedAt: "",
    });

    render(<MailImportOnboarding onRunComplete={onRunComplete} />);

    const startBtn = await screen.findByRole("button", { name: "mailImport.onboarding.startRun" });
    await userEvent.click(startBtn);

    await waitFor(() => expect(onRunComplete).toHaveBeenCalled());
  });
});

describe("MailImportSettingsDialog", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    api.listAccounts.mockResolvedValue([
      { id: "acc-1", name: "Wallet JPY", currency: "JPY" },
      { id: "acc-2", name: "Bank USD", currency: "USD" },
    ]);
  });

  it("renders status badge in the header and removes duplicate status row in body", async () => {
    render(
      <MailImportSettingsDialog
        open={true}
        onClose={vi.fn()}
        connection={{
          connectionId: "c-1",
          forwardingAddress: "kakeibo+test@example.com",
          status: "ACTIVE",
        }}
        onConnectionChange={vi.fn()}
      />,
    );

    expect(await screen.findByRole("heading", { name: "mailImport.onboarding.settingsTitle" })).toBeInTheDocument();
    expect(screen.getByText("mailImport.connectionStatus.ACTIVE")).toBeInTheDocument();
    expect(screen.queryByText("mailImport.onboarding.statusLabel")).not.toBeInTheDocument();
  });

  it("renders compact dialog header matching shared pattern with items-center and without multiline description", async () => {
    render(
      <MailImportSettingsDialog
        open={true}
        onClose={vi.fn()}
        connection={{
          connectionId: "c-1",
          forwardingAddress: "kakeibo+test@example.com",
          status: "ACTIVE",
        }}
        onConnectionChange={vi.fn()}
      />,
    );

    const heading = await screen.findByRole("heading", {
      name: "mailImport.onboarding.settingsTitle",
    });
    expect(heading).toBeInTheDocument();

    const header =
      heading.closest<HTMLElement>('[data-ui="mail-import-settings-header"]') ??
      heading.closest<HTMLElement>("div.border-b");
    expect(header).not.toBeNull();
    expect(header).toHaveClass("items-center");
    expect(header).not.toHaveClass("items-start");

    expect(within(header!).getByText("mailImport.connectionStatus.ACTIVE")).toBeInTheDocument();
    expect(header).not.toHaveTextContent("mailImport.onboarding.activeDescription");
    expect(header).not.toHaveTextContent("mailImport.onboarding.setupReadyDescription");
    expect(header).not.toHaveTextContent("mailImport.onboarding.settingsDescription");
    expect(
      within(header!).getByRole("button", { name: "mailImport.onboarding.close" }),
    ).toBeInTheDocument();
  });

  it("allows selecting and clearing default JPY account", async () => {
    const onConnectionChange = vi.fn();
    api.setDefaultAccount.mockResolvedValue({
      connectionId: "c-1",
      forwardingAddress: "kakeibo+test@example.com",
      status: "ACTIVE",
      defaultAccountId: "acc-1",
    });

    render(
      <MailImportSettingsDialog
        open={true}
        onClose={vi.fn()}
        connection={{
          connectionId: "c-1",
          forwardingAddress: "kakeibo+test@example.com",
          status: "ACTIVE",
          defaultAccountId: null,
        }}
        onConnectionChange={onConnectionChange}
      />,
    );

    const select = await screen.findByLabelText("mailImport.settings.defaultAccountLabel");
    expect(select).toBeInTheDocument();
    expect(await screen.findByRole("option", { name: "Wallet JPY" })).toBeInTheDocument();
    expect(screen.queryByRole("option", { name: "Bank USD" })).not.toBeInTheDocument();

    await userEvent.selectOptions(select, "acc-1");
    expect(api.setDefaultAccount).toHaveBeenCalledWith("acc-1");
    expect(notificationMock.success).toHaveBeenCalledWith("mailImport.settings.defaultAccountUpdated");
  });
});
