import { describe, it, expect, vi, beforeEach } from "vitest";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { I18nProvider } from "../components/i18n-provider";
import { CsvImportFlow } from "../features/import-csv/CsvImportFlow";
import * as importApi from "../features/import-csv/api";
import * as accountsApi from "../features/accounts/api";
import * as categoriesApi from "../features/categories/api";
import { BffRequestError } from "../lib/bff-request";
import type { Locale } from "../i18n/translations";

function renderCsvFlow(locale: Locale = "vi") {
  window.localStorage.setItem("lang", locale);
  return render(
    <I18nProvider>
      <CsvImportFlow />
    </I18nProvider>,
  );
}

vi.mock("../components/notification-provider", () => ({
  useNotification: () => ({
    success: vi.fn(),
    error: vi.fn(),
    info: vi.fn(),
    notify: vi.fn(),
  }),
}));

describe("CsvImportFlow (preset-based PayPay & Kakeibo Export)", () => {
  beforeEach(() => {
    vi.clearAllMocks();

    vi.spyOn(importApi, "listCsvPresets").mockResolvedValue({
      presets: [
        {
          presetId: "PAYPAY",
          schemaVersion: 1,
          label: "PayPay (JP / EN)",
          description: "PayPay history CSV",
          supportedEncodings: ["UTF-8"],
          supportedDelimiters: [","],
          options: [],
        },
        {
          presetId: "KAKEIBO_EXPORT",
          schemaVersion: 1,
          label: "Kakeibo Export",
          description: "Kakeibo transaction export CSV",
          supportedEncodings: ["UTF-8"],
          supportedDelimiters: [","],
          options: [],
        },
      ],
    });

    vi.spyOn(accountsApi, "listAccounts").mockResolvedValue([
      {
        id: "acc-jpy-1",
        name: "PayPay Balance",
        type: "ewallet",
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

    vi.spyOn(importApi, "listImportHistory").mockResolvedValue({
      items: [
        {
          sessionId: "hist-1",
          originalFilename: "paypay_oct.csv",
          presetId: "PAYPAY",
          schemaVersion: 1,
          detectedEncoding: "UTF-8",
          detectedDelimiter: ",",
          status: "COMMITTED",
          totalRows: 10,
          validRows: 6,
          errorRows: 1,
          committedCount: 6,
          skippedCount: 4,
          filteredCount: 2,
          duplicateCount: 1,
          hasErrorReport: false,
          createdAt: "2026-10-15T10:00:00Z",
          expiresAt: "2026-10-16T10:00:00Z",
        },
      ],
    });
  });

  it("renders CSV upload stage with supported presets and history four counters", async () => {
    renderCsvFlow("vi");

    expect(screen.getByRole("heading", { name: "CSV" })).toBeInTheDocument();
    expect(screen.getByLabelText("Định dạng CSV")).toBeInTheDocument();

    await waitFor(() => {
      expect(screen.getByText("paypay_oct.csv")).toBeInTheDocument();
      expect(screen.getByText("PayPay")).toBeInTheDocument();
    });
    expect(screen.queryByText("Tải CSV lỗi")).not.toBeInTheDocument();
  });

  it("stays on upload step and renders server diagnostics for unsupported CSV format", async () => {
    vi.spyOn(importApi, "uploadCsvFile").mockRejectedValue(
      new BffRequestError({
        status: 422,
        code: "CSV_PRESET_UNSUPPORTED",
        serverMessage: "Header PayPay thiếu cột bắt buộc.",
        details: {
          diagnostics: [
            {
              presetId: "PAYPAY",
              missingColumns: ["Transaction ID"],
              duplicateColumns: [],
            },
          ],
        },
      }),
    );

    renderCsvFlow("vi");
    const file = new File(["Date,Amount,Credit Card\n2026-08-01,100,VISA\n"], "custom.csv", {
      type: "text/csv",
    });
    const fileInput = document.querySelector('input[type="file"]') as HTMLInputElement;
    await userEvent.upload(fileInput, file);

    await waitFor(() => {
      const alert = screen.getByRole("alert");
      expect(alert).toHaveTextContent("Header PayPay thiếu cột bắt buộc.");
      expect(alert).toHaveTextContent("Transaction ID");
    });
  });

  it("configures PayPay preset options, renders missing account guidance, and shows 4 counters after commit", async () => {
    vi.spyOn(importApi, "uploadCsvFile").mockResolvedValue({
      sessionId: "session-paypay-1",
      presetId: "PAYPAY",
      schemaVersion: 1,
      presetLabel: "PayPay (JP / EN)",
      detectedEncoding: "UTF-8",
      detectedDelimiter: ",",
      headers: [
        "Date & Time",
        "Amount Outgoing (Yen)",
        "Amount Incoming (Yen)",
        "Transaction Type",
        "Business Name",
        "Method",
        "Transaction ID",
      ],
      previewRows: [["2026/10/01 09:00:00", "1500", "-", "Payment", "Sample Cafe", "PayPay Balance", "TX_1"]],
      estimatedTotalRows: 10,
      presetMetadata: {
        paypay: {
          methods: [
            {
              methodKey: "PAYPAY_BALANCE",
              displayLabel: "PayPay Balance",
              autoCreatable: true,
              combinedSource: false,
              suggestedAccountType: "ewallet",
              suggestedProvider: "paypay",
              defaultRowCount: 6,
              withPointsRowCount: 6,
              suggestedAccountId: "acc-jpy-1",
            },
            {
              methodKey: "COMBINED:PAYPAY_BALANCE+PAYPAY_POINT",
              displayLabel: "PayPay Balance + PayPay Point",
              autoCreatable: false,
              combinedSource: true,
              defaultRowCount: 1,
              withPointsRowCount: 1,
            },
          ],
        },
      },
    });

    vi.spyOn(importApi, "updateSessionConfig")
      .mockRejectedValueOnce(
        new BffRequestError({
          status: 400,
          code: "CSV_INVALID_CONFIGURATION",
          serverMessage: "Chưa ghép tài khoản cho phương thức: PayPay Balance + PayPay Point",
          details: { missingMethods: ["PayPay Balance + PayPay Point"] },
        }),
      )
      .mockResolvedValueOnce({
        sessionId: "session-paypay-1",
        originalFilename: "paypay.csv",
        presetId: "PAYPAY",
        schemaVersion: 1,
        detectedEncoding: "UTF-8",
        detectedDelimiter: ",",
        status: "MAPPED",
        totalRows: 10,
        filteredCount: 0,
        duplicateCount: 0,
        hasErrorReport: false,
        createdAt: "2026-10-15T10:00:00Z",
        expiresAt: "2026-10-16T10:00:00Z",
      });

    vi.spyOn(importApi, "commitImport").mockResolvedValue({
      sessionId: "session-paypay-1",
      importedCount: 6,
      errorCount: 1,
      filteredCount: 2,
      duplicateCount: 1,
      errorReportAvailable: true,
    });

    renderCsvFlow("vi");

    await screen.findByRole("option", { name: "PayPay (JP / EN)" });
    const presetSelect = screen.getByLabelText("Định dạng CSV");
    await userEvent.selectOptions(presetSelect, "PAYPAY");

    const file = new File(["Date & Time,Amount Outgoing (Yen)\n"], "paypay.csv", { type: "text/csv" });
    const fileInput = document.querySelector('input[type="file"]') as HTMLInputElement;
    await userEvent.upload(fileInput, file);

    await waitFor(() => {
      expect(screen.getByText("Cấu hình nhập PayPay CSV")).toBeInTheDocument();
    });

    // Point movement checkbox defaults to unchecked and Top-Up notice is shown
    const pointsCheckbox = screen.getByRole("checkbox", { name: /Bao gồm biến động điểm PayPay/i });
    expect(pointsCheckbox).not.toBeChecked();
    expect(screen.getByText(/Top-Up \/ チャージ/i)).toBeInTheDocument();

    // Switch to BY_METHOD and trigger missing-account configuration error from server
    await userEvent.click(screen.getByRole("button", { name: /Ghép theo phương thức/i }));
    expect(screen.getByText(/PayPay Balance \+ PayPay Point/)).toBeInTheDocument();

    await userEvent.click(screen.getByRole("button", { name: "Xác nhận & Import" }));

    await waitFor(() => {
      const alert = screen.getByRole("alert");
      expect(alert).toHaveTextContent("PayPay Balance + PayPay Point");
    });

    // Fix missing method mapping and commit
    await userEvent.selectOptions(
      screen.getByLabelText("Tài khoản cho PayPay Balance + PayPay Point"),
      "acc-jpy-1",
    );
    await userEvent.click(screen.getByRole("button", { name: "Xác nhận & Import" }));

    await waitFor(() => {
      expect(screen.getByText("Hoàn tất Import dữ liệu CSV")).toBeInTheDocument();
    });
    expect(screen.getByText("Đã ghi mới")).toBeInTheDocument();
    expect(screen.getAllByText("Đã lọc").length).toBeGreaterThanOrEqual(1);
    expect(screen.getByText("Trùng lặp")).toBeInTheDocument();
    expect(screen.getByText("Dòng lỗi")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: /Tải file báo cáo lỗi CSV/i })).toBeInTheDocument();
  });

  it("maps Kakeibo Export categories independently by name and transaction type", async () => {
    vi.spyOn(categoriesApi, "listCategories").mockResolvedValue([
      {
        id: "cat-other-inc",
        name: "Other",
        type: "income",
        parentId: undefined,
        sortOrder: 1,
        icon: "other",
        color: "#10b981",
      },
      {
        id: "cat-other-exp",
        name: "Other",
        type: "expense",
        parentId: undefined,
        sortOrder: 2,
        icon: "other",
        color: "#ef4444",
      },
    ]);

    vi.spyOn(importApi, "uploadCsvFile").mockResolvedValue({
      sessionId: "session-kakeibo-1",
      presetId: "KAKEIBO_EXPORT",
      schemaVersion: 1,
      presetLabel: "Kakeibo Export",
      detectedEncoding: "UTF-8",
      detectedDelimiter: ",",
      headers: ["txn_date", "type", "amount", "currency", "account_name", "category_name"],
      previewRows: [["2026-10-01", "income", "1000", "JPY", "PayPay Balance", "Other"]],
      estimatedTotalRows: 2,
      presetMetadata: {
        kakeiboExport: {
          accounts: [
            {
              name: "PayPay Balance",
              currencies: ["JPY"],
              suggestedAccountId: "acc-jpy-1",
              ambiguous: false,
            },
          ],
          categories: [
            {
              mappingKey: "income:Other",
              name: "Other",
              transactionType: "income",
              transactionTypes: ["income"],
              suggestedCategoryId: "cat-other-inc",
              ambiguous: false,
            },
            {
              mappingKey: "expense:Other",
              name: "Other",
              transactionType: "expense",
              transactionTypes: ["expense"],
              suggestedCategoryId: "cat-other-exp",
              ambiguous: false,
            },
          ],
        },
      },
    });

    const updateSpy = vi.spyOn(importApi, "updateSessionConfig").mockResolvedValue({
      sessionId: "session-kakeibo-1",
      originalFilename: "kakeibo_export.csv",
      presetId: "KAKEIBO_EXPORT",
      schemaVersion: 1,
      detectedEncoding: "UTF-8",
      detectedDelimiter: ",",
      status: "MAPPED",
      totalRows: 2,
      filteredCount: 0,
      duplicateCount: 0,
      hasErrorReport: false,
      createdAt: "2026-10-15T10:00:00Z",
      expiresAt: "2026-10-16T10:00:00Z",
    });

    vi.spyOn(importApi, "commitImport").mockResolvedValue({
      sessionId: "session-kakeibo-1",
      importedCount: 2,
      errorCount: 0,
      filteredCount: 0,
      duplicateCount: 0,
      errorReportAvailable: false,
    });

    renderCsvFlow("vi");
    const file = new File(["txn_date,type\n"], "kakeibo_export.csv", { type: "text/csv" });
    const fileInput = document.querySelector('input[type="file"]') as HTMLInputElement;
    await userEvent.upload(fileInput, file);

    const incomeSelect = await screen.findByLabelText("Ghép danh mục Other (income)");
    const expenseSelect = await screen.findByLabelText("Ghép danh mục Other (expense)");

    expect(incomeSelect).toHaveValue("cat-other-inc");
    expect(expenseSelect).toHaveValue("cat-other-exp");

    await userEvent.click(screen.getByRole("button", { name: "Xác nhận & Import" }));

    await waitFor(() => {
      expect(updateSpy).toHaveBeenCalledWith("session-kakeibo-1", {
        presetOptions: {
          accountMappings: { "PayPay Balance": "acc-jpy-1" },
          categoryMappings: {
            "income:Other": "cat-other-inc",
            "expense:Other": "cat-other-exp",
          },
        },
        unmatchedStrategy: "STRICT",
        targetAccountId: null,
      });
    });
  });

  it("renders CSV upload stage in English and Japanese locales", async () => {
    const first = renderCsvFlow("en");
    expect(screen.getByLabelText("CSV preset")).toBeInTheDocument();
    expect(screen.getByRole("option", { name: "Auto-detect (Recommended)" })).toBeInTheDocument();
    expect(screen.getByText("Choose file from computer")).toBeInTheDocument();
    first.unmount();

    renderCsvFlow("ja");
    expect(screen.getByLabelText("CSV プリセット")).toBeInTheDocument();
    expect(screen.getByRole("option", { name: "自動検出（推奨）" })).toBeInTheDocument();
    expect(screen.getByText("ファイルを選択")).toBeInTheDocument();
  });
});
