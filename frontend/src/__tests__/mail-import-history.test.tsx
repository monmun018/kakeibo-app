import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";

const api = vi.hoisted(() => ({
  listRuns: vi.fn(),
  getRun: vi.fn(),
  mailImportErrorMessage: vi.fn(() => "mailImport.errors.run"),
}));
const i18n = vi.hoisted(() => ({ lang: "en" as "en" | "ja" | "vi" }));

const t = (key: string, params?: Record<string, number | string>) =>
  ({
    "mailImport.title": "Mail Import",
    "mailImport.history.title": "Import history",
    "mailImport.history.description": "Review past email imports and their status.",
    "mailImport.history.empty": "No import runs yet.",
    "mailImport.history.emptyDescription": "Past email sync operations will appear here.",
    "mailImport.history.backToQueue": "Back to review queue",
    "mailImport.history.detailTitle": "Import run details",
    "mailImport.history.range": "Import period",
    "mailImport.history.status": "Status",
    "mailImport.history.startedAt": "Started at",
    "mailImport.history.updatedAt": "Updated at",
    "mailImport.history.attempts": "Attempts",
    "mailImport.history.runId": "Run ID",
    "mailImport.history.viewDetail": "View details",
    "mailImport.history.previous": "Previous",
    "mailImport.history.next": "Next",
    "mailImport.history.pageInfo": `Page ${params?.page}`,
    "mailImport.history.summaryUnavailable":
      "Per-batch candidate breakdown and spending totals are not available in current read data.",
    "mailImport.ranges.2w": "Last 2 weeks",
    "mailImport.ranges.1m": "Last month",
    "mailImport.ranges.3m": "Last 3 months",
    "mailImport.run.status.SUCCEEDED": "Succeeded",
    "mailImport.run.status.PARTIAL": "Partial",
    "mailImport.run.status.FAILED_PERMANENT": "Failed",
    "mailImport.queue.actions": "Actions",
    "common.loading": "Loading…",
    "common.refresh": "Refresh",
    "common.close": "Close",
    "intake.tabs.email": "Email",
  })[key] || key;

vi.mock("../features/mail-import/api", () => api);
vi.mock("../components/i18n-provider", () => ({ useI18n: () => ({ t, lang: i18n.lang }) }));

import { MailImportHistoryScreen } from "../features/mail-import/MailImportHistoryScreen";

describe("Mail import history screen", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    i18n.lang = "en";
  });

  it("renders empty state when there are no import runs", async () => {
    api.listRuns.mockResolvedValue({ items: [], page: 0, size: 20 });
    render(<MailImportHistoryScreen />);

    expect(await screen.findByText("No import runs yet.")).toBeInTheDocument();
    expect(screen.getByText("Past email sync operations will appear here.")).toBeInTheDocument();
    expect(screen.getAllByRole("link", { name: "Back to review queue" }).length).toBeGreaterThan(0);
  });

  it("renders list of runs with truthful fields and locale formatting", async () => {
    api.listRuns.mockResolvedValue({
      items: [
        {
          id: "run-test-123",
          range: "2w",
          status: "SUCCEEDED",
          attemptCount: 1,
          createdAt: "2026-08-20T10:00:00.000Z",
          updatedAt: "2026-08-20T10:05:00.000Z",
        },
      ],
      page: 0,
      size: 20,
    });

    render(<MailImportHistoryScreen />);

    const runItems = await screen.findAllByText("run-test-123");
    expect(runItems.length).toBeGreaterThan(0);
    expect(screen.getAllByText("Last 2 weeks").length).toBeGreaterThan(0);
    expect(screen.getAllByText("Succeeded").length).toBeGreaterThan(0);
    expect(screen.getAllByText("1").length).toBeGreaterThan(0);
    expect(screen.getAllByRole("button", { name: "View details" }).length).toBeGreaterThan(0);

    // Verify no fabricated fields
    expect(screen.queryByText(/exchange rate/i)).not.toBeInTheDocument();
    expect(screen.queryByText(/confidence/i)).not.toBeInTheDocument();
    expect(screen.queryByText(/auto-confirm/i)).not.toBeInTheDocument();
  });

  it("formats run timestamps using the selected application locale", async () => {
    i18n.lang = "ja";
    const createdAt = "2026-08-20T10:00:00.000Z";
    api.listRuns.mockResolvedValue({
      items: [
        {
          id: "run-locale-check",
          range: "2w",
          status: "SUCCEEDED",
          attemptCount: 1,
          createdAt,
          updatedAt: createdAt,
        },
      ],
      page: 0,
      size: 20,
    });

    render(<MailImportHistoryScreen />);

    const expected = new Date(createdAt).toLocaleString("ja-JP");
    expect(await screen.findAllByText(expected)).not.toHaveLength(0);
  });

  it("renders error state on API failure and retries successfully", async () => {
    const user = userEvent.setup();
    api.listRuns.mockRejectedValueOnce(new Error("Network failed"));

    render(<MailImportHistoryScreen />);

    expect(await screen.findByText("mailImport.errors.run")).toBeInTheDocument();
    const retryBtn = screen.getByRole("button", { name: "Refresh" });

    api.listRuns.mockResolvedValueOnce({
      items: [
        {
          id: "run-after-retry",
          range: "1m",
          status: "PARTIAL",
          attemptCount: 2,
          createdAt: "2026-08-21T10:00:00.000Z",
          updatedAt: "2026-08-21T10:05:00.000Z",
        },
      ],
      page: 0,
      size: 20,
    });

    await user.click(retryBtn);

    const retryItems = await screen.findAllByText("run-after-retry");
    expect(retryItems.length).toBeGreaterThan(0);
    expect(screen.getAllByText("Last month").length).toBeGreaterThan(0);
    expect(screen.getAllByText("Partial").length).toBeGreaterThan(0);
  });

  it("opens run detail dialog displaying truthful fields and summary unavailable message", async () => {
    const user = userEvent.setup();
    api.listRuns.mockResolvedValue({
      items: [
        {
          id: "run-detail-check",
          range: "3m",
          status: "FAILED_PERMANENT",
          attemptCount: 3,
          createdAt: "2026-08-22T08:00:00.000Z",
          updatedAt: "2026-08-22T08:02:00.000Z",
        },
      ],
      page: 0,
      size: 20,
    });

    render(<MailImportHistoryScreen />);

    const detailButtons = await screen.findAllByRole("button", { name: "View details" });
    await user.click(detailButtons[0]);

    const dialog = await screen.findByRole("dialog");
    expect(dialog).toBeInTheDocument();
    expect(dialog).toHaveTextContent("Import run details");
    expect(dialog).toHaveTextContent("run-detail-check");
    expect(dialog).toHaveTextContent("Last 3 months");
    expect(dialog).toHaveTextContent("Failed");
    expect(dialog).toHaveTextContent("3");
    expect(dialog).toHaveTextContent(
      "Per-batch candidate breakdown and spending totals are not available in current read data.",
    );

    // Close the dialog
    const closeButtons = screen.getAllByRole("button", { name: "Close" });
    await user.click(closeButtons[0]);
    await waitFor(() => expect(screen.queryByRole("dialog")).not.toBeInTheDocument());
  });

  it("supports pagination controls", async () => {
    const user = userEvent.setup();
    const twentyItems = Array.from({ length: 20 }, (_, index) => ({
      id: `run-${index + 1}`,
      range: "2w" as const,
      status: "SUCCEEDED" as const,
      attemptCount: 1,
      createdAt: "2026-08-20T10:00:00.000Z",
      updatedAt: "2026-08-20T10:05:00.000Z",
    }));

    api.listRuns.mockResolvedValueOnce({
      items: twentyItems,
      page: 0,
      size: 20,
    });

    render(<MailImportHistoryScreen />);

    const firstRunItems = await screen.findAllByText("run-1");
    expect(firstRunItems.length).toBeGreaterThan(0);
    expect(screen.getByText("Page 1")).toBeInTheDocument();

    const nextBtn = screen.getByRole("button", { name: "Next" });
    expect(nextBtn).toBeEnabled();

    api.listRuns.mockResolvedValueOnce({
      items: [
        {
          id: "run-21",
          range: "2w",
          status: "SUCCEEDED",
          attemptCount: 1,
          createdAt: "2026-08-20T10:00:00.000Z",
          updatedAt: "2026-08-20T10:05:00.000Z",
        },
      ],
      page: 1,
      size: 20,
    });

    await user.click(nextBtn);

    await waitFor(() => expect(api.listRuns).toHaveBeenCalledWith(1, 20));
  });

  it("keeps the current page visible and shows retry feedback when the next page fails", async () => {
    const user = userEvent.setup();
    const twentyItems = Array.from({ length: 20 }, (_, index) => ({
      id: `run-${index + 1}`,
      range: "2w" as const,
      status: "SUCCEEDED" as const,
      attemptCount: 1,
      createdAt: "2026-08-20T10:00:00.000Z",
      updatedAt: "2026-08-20T10:05:00.000Z",
    }));
    api.listRuns.mockResolvedValueOnce({ items: twentyItems, page: 0, size: 20 });

    render(<MailImportHistoryScreen />);
    await screen.findAllByText("run-1");
    api.listRuns.mockRejectedValueOnce(new Error("Network failed"));

    await user.click(screen.getByRole("button", { name: "Next" }));

    expect(await screen.findByText("mailImport.errors.run")).toBeInTheDocument();
    expect(screen.getByText("Page 1")).toBeInTheDocument();
    expect(screen.getAllByText("run-1").length).toBeGreaterThan(0);
  });

  it("disables next after probing an empty page beyond an exact page-sized result", async () => {
    const user = userEvent.setup();
    const twentyItems = Array.from({ length: 20 }, (_, index) => ({
      id: `run-${index + 1}`,
      range: "2w" as const,
      status: "SUCCEEDED" as const,
      attemptCount: 1,
      createdAt: "2026-08-20T10:00:00.000Z",
      updatedAt: "2026-08-20T10:05:00.000Z",
    }));
    api.listRuns.mockResolvedValueOnce({ items: twentyItems, page: 0, size: 20 });

    render(<MailImportHistoryScreen />);
    await screen.findAllByText("run-1");
    api.listRuns.mockResolvedValueOnce({ items: [], page: 1, size: 20 });

    await user.click(screen.getByRole("button", { name: "Next" }));

    await waitFor(() => expect(api.listRuns).toHaveBeenCalledWith(1, 20));
    expect(screen.getByText("Page 1")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Next" })).toBeDisabled();
    expect(screen.getAllByText("run-1").length).toBeGreaterThan(0);
  });

  it("omits standalone page header, shell wrapper, and back link when embedded=true", async () => {
    api.listRuns.mockResolvedValue({
      items: [
        {
          id: "run-embedded-1",
          range: "2w",
          status: "SUCCEEDED",
          attemptCount: 1,
          createdAt: "2026-08-20T10:00:00.000Z",
          updatedAt: "2026-08-20T10:05:00.000Z",
        },
      ],
      page: 0,
      size: 20,
    });

    render(<MailImportHistoryScreen embedded />);

    const items = await screen.findAllByText("run-embedded-1");
    expect(items.length).toBeGreaterThan(0);
    expect(screen.queryByText("Review past email imports and their status.")).not.toBeInTheDocument();
    expect(screen.queryByRole("link", { name: "Back to review queue" })).not.toBeInTheDocument();
  });

  it("omits back link in empty state when embedded=true", async () => {
    api.listRuns.mockResolvedValue({ items: [], page: 0, size: 20 });

    render(<MailImportHistoryScreen embedded />);

    expect(await screen.findByText("No import runs yet.")).toBeInTheDocument();
    expect(screen.queryByRole("link", { name: "Back to review queue" })).not.toBeInTheDocument();
  });
});
