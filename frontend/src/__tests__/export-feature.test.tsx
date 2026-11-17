import { describe, expect, it, vi, beforeEach } from "vitest";
import { render, screen, fireEvent, waitFor, within } from "@testing-library/react";
import { I18nProvider } from "../components/i18n-provider";
import { BffRequestError } from "../lib/bff-request";
import * as exportApi from "../features/export/api";
import * as accountsApi from "../features/accounts/api";
import * as categoriesApi from "../features/categories/api";
import { ExportScreen } from "../features/export/ExportScreen";
import type { ExportJob } from "../features/export/model";

vi.mock("../components/notification-provider", () => ({
  useNotification: () => ({
    success: vi.fn(),
    error: vi.fn(),
    info: vi.fn(),
  }),
}));

describe("Export Feature Screen", () => {
  const mockJob: ExportJob = {
    jobId: "00000000-0000-7000-8000-000000000501",
    exportType: "TRANSACTIONS",
    format: "CSV",
    scope: "FILTERED",
    status: "COMPLETED",
    rowCount: 42,
    fileSizeBytes: 2048,
    createdAt: "2026-08-19T00:00:00Z",
    completedAt: "2026-08-19T00:00:02Z",
    expiresAt: "2026-08-20T00:00:00Z",
  };

  beforeEach(() => {
    vi.clearAllMocks();
    vi.spyOn(accountsApi, "listAccounts").mockResolvedValue([
      {
        id: "acc-1",
        name: "Tiền mặt",
        type: "cash",
        currency: "JPY",
        startingBalance: 0,
        startingBalanceAt: "2026-08-01",
        currentBalance: 10000,
        createdAt: "2026-08-01T00:00:00Z",
        updatedAt: "2026-08-01T00:00:00Z",
      },
    ]);
    vi.spyOn(categoriesApi, "listCategories").mockResolvedValue([
      {
        id: "cat-1",
        name: "Ăn uống",
        type: "expense",
        parentId: undefined,
        sortOrder: 1,
        icon: "food",
        color: "#f59e0b",
      },
    ]);
    vi.spyOn(exportApi, "listExportJobs").mockResolvedValue({
      items: [mockJob],
    });
    vi.spyOn(exportApi, "createTransactionExport").mockResolvedValue({
      ...mockJob,
      jobId: "00000000-0000-7000-8000-000000000502",
      status: "QUEUED",
    });
  });

  it("renders export configuration and recent export history", async () => {
    render(<I18nProvider><ExportScreen /></I18nProvider>);

    expect(screen.queryByRole("heading", { level: 1 })).not.toBeInTheDocument();
    expect(screen.getByText("Cấu hình xuất dữ liệu giao dịch")).toBeInTheDocument();
    expect(screen.getByText("Lịch sử các lần xuất gần đây")).toBeInTheDocument();

    await waitFor(() => {
      expect(screen.getByText("Tiền mặt (JPY)")).toBeInTheDocument();
      expect(screen.getByText("Ăn uống (Chi tiêu)")).toBeInTheDocument();
      expect(screen.getByText("42")).toBeInTheDocument();
      expect(screen.getByText("Hoàn thành")).toBeInTheDocument();
    });
  });

  it("submits transaction export request on form submit", async () => {
    render(<I18nProvider><ExportScreen /></I18nProvider>);

    await waitFor(() => {
      expect(screen.getByText("Bắt đầu xuất dữ liệu")).toBeInTheDocument();
    });

    const submitBtn = screen.getByText("Bắt đầu xuất dữ liệu");
    fireEvent.click(submitBtn);

    await waitFor(() => {
      expect(exportApi.createTransactionExport).toHaveBeenCalled();
    });
  });

  it("verifies an emailed code to retry the same export request with a one-time grant", async () => {
    const target = "transactions:server-normalized-filter";
    vi.mocked(exportApi.createTransactionExport).mockRejectedValueOnce(new BffRequestError({
      status: 403,
      code: "REAUTH_REQUIRED",
      details: { action: "CREATE_TRANSACTION_EXPORT", target, allowedMethods: ["EMAIL_OTP"] },
    }));
    const fetchMock = vi.fn(async (path: string) => path.endsWith("/send")
      ? Response.json({ emailHint: "j***@example.com", resendAvailableAt: new Date(Date.now() + 60_000) })
      : Response.json({ verified: true, grantId: "export-grant" }));
    vi.stubGlobal("fetch", fetchMock);

    render(<I18nProvider><ExportScreen /></I18nProvider>);
    fireEvent.click(screen.getByRole("button", { name: "Bắt đầu xuất dữ liệu" }));
    const dialog = await screen.findByRole("dialog", { name: "Confirm your identity" });
    expect(fetchMock).not.toHaveBeenCalled();
    fireEvent.click(within(dialog).getByRole("button", { name: "Send code" }));
    const code = await within(dialog).findByLabelText("Verification code");
    expect(within(dialog).getByText(/j\*\*\*@example\.com/)).toBeInTheDocument();
    fireEvent.change(code, { target: { value: "123456" } });
    fireEvent.click(within(dialog).getByRole("button", { name: "Verify and continue" }));

    await waitFor(() => expect(exportApi.createTransactionExport).toHaveBeenCalledTimes(2));
    const [initialInput] = vi.mocked(exportApi.createTransactionExport).mock.calls[0];
    expect(exportApi.createTransactionExport).toHaveBeenLastCalledWith(initialInput, "export-grant");
    expect(fetchMock).toHaveBeenCalledWith("/api/auth/reauth/email/verify", expect.objectContaining({
      body: JSON.stringify({ action: "CREATE_TRANSACTION_EXPORT", target, code: "123456" }),
    }));
    vi.unstubAllGlobals();
  });
});
