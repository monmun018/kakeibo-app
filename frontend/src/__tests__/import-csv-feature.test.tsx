import { describe, it, expect, vi, beforeEach } from "vitest";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { CsvImportFlow } from "../features/import-csv/CsvImportFlow";
import * as importApi from "../features/import-csv/api";
import * as accountsApi from "../features/accounts/api";
import * as categoriesApi from "../features/categories/api";

vi.mock("../components/notification-provider", () => ({
  useNotification: () => ({
    success: vi.fn(),
    error: vi.fn(),
    info: vi.fn(),
    notify: vi.fn(),
  }),
}));

describe("CsvImportFlow", () => {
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

    vi.spyOn(importApi, "listImportHistory").mockResolvedValue({ items: [] });
  });

  it("renders upload stage initially", async () => {
    render(<CsvImportFlow />);

    expect(screen.queryByRole("heading", { level: 1 })).not.toBeInTheDocument();
    expect(screen.getByText("Kéo thả file CSV vào đây, hoặc click để chọn file")).toBeInTheDocument();
  });

  it("progresses to mapping step after file upload", async () => {
    vi.spyOn(importApi, "uploadCsvFile").mockResolvedValue({
      sessionId: "session-123",
      detectedEncoding: "UTF-8",
      detectedDelimiter: ",",
      headers: ["Date", "Amount", "Category"],
      suggestedMapping: {
        txnDateColumn: "Date",
        amountColumn: "Amount",
        categoryColumn: "Category",
      },
      previewRows: [["2026-08-01", "1500", "Ăn uống"]],
      estimatedTotalRows: 1,
    });

    render(<CsvImportFlow />);

    const file = new File(["Date,Amount,Category\n2026-08-01,1500,Ăn uống\n"], "test.csv", {
      type: "text/csv",
    });

    const fileInput = document.querySelector('input[type="file"]') as HTMLInputElement;
    expect(fileInput).toBeInTheDocument();

    await userEvent.upload(fileInput, file);

    await waitFor(() => {
      expect(screen.getByText("Ghép các cột dữ liệu từ CSV")).toBeInTheDocument();
      expect(screen.getByText("Xem trước 10 dòng mẫu từ file")).toBeInTheDocument();
    });
  });
});
