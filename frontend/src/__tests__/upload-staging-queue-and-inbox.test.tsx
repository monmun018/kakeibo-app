import { beforeEach, describe, it, expect, vi } from "vitest";
import { render, screen, fireEvent, waitFor } from "@testing-library/react";
import React from "react";
import { I18nProvider } from "../components/i18n-provider";
import { ShellHeader } from "../components/shell/ShellHeader";
import type { ReceiptSummary } from "../features/receipts/model";
import { UploadStagingQueue } from "../features/receipts/components/UploadStagingQueue";
import { ReceiptInboxScreen } from "../features/receipts/ReceiptInboxScreen";

// Mock router & pathname
const mockPush = vi.fn();
vi.mock("next/navigation", () => ({
  useRouter: () => ({
    push: mockPush,
  }),
  usePathname: () => "/tools/receipt-ocr",
}));

// Mock api
vi.mock("../features/receipts/api", () => ({
  fetchReceipts: vi.fn(),
  fetchReceiptCapabilities: vi.fn().mockResolvedValue({
    maxFileBytes: 10485760,
    maxPagesPerReceipt: 1,
    maxReceiptsPerBatch: 10,
    supportedMimeTypes: ["image/jpeg", "image/png"],
    processingMode: "jp-local",
    profile: "jp-receipt-v1",
  }),
  retryReceipt: vi.fn(),
  createUploadManifest: vi.fn(),
  uploadAssetBinary: vi.fn(),
  completeUpload: vi.fn(),
}));

beforeEach(() => localStorage.setItem("lang", "vi"));

const renderLocalized = (children: React.ReactElement) => render(children, { wrapper: I18nProvider });

describe("Receipt upload queue", () => {
  it("offers a separate rear-camera input and uses the supported file types", () => {
    const { container } = renderLocalized(
      <UploadStagingQueue
        capabilities={{
          maxFileBytes: 10 * 1024 * 1024,
          maxPagesPerReceipt: 1,
          maxReceiptsPerBatch: 10,
          supportedMimeTypes: ["image/jpeg", "image/png"],
        }}
      />,
    );
    expect(screen.getByRole("button", { name: "Chụp ảnh" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Chọn tệp" })).toBeInTheDocument();
    expect(container.querySelector("input[multiple]")).toHaveAttribute("accept", "image/jpeg,image/png");
    expect(container.querySelector("input[capture]")).toHaveAttribute("capture", "environment");
  });

  it("preserves failed items in queue on upload error and allows retry (H03)", async () => {
    const onUploadStartMock = vi.fn().mockImplementation(async (items, sameReceipt, updateProgress) => {
      // simulate failure on item
      updateProgress(items[0].id, {
        status: "failed",
        errorMessage: "Dung lượng tệp vượt quá giới hạn",
      });
      throw new Error("Tải lên thất bại");
    });

    renderLocalized(<UploadStagingQueue onUploadStart={onUploadStartMock} />);

    // Add a file
    const file = new File(["dummy content"], "receipt-test.jpg", { type: "image/jpeg" });
    const input = document.querySelector('input[type="file"]') as HTMLInputElement;

    fireEvent.change(input, { target: { files: [file] } });

    expect(screen.getByText("receipt-test.jpg")).toBeInTheDocument();

    const uploadBtn = screen.getByRole("button", { name: /Đọc hóa đơn/i });
    fireEvent.click(uploadBtn);

    await waitFor(() => {
      expect(screen.getByText("Dung lượng tệp vượt quá giới hạn")).toBeInTheDocument();
    });

    // Item must still be in the document (not removed)
    expect(screen.getByText("receipt-test.jpg")).toBeInTheDocument();
    // Bulk retry button should appear
    const retryBtn = screen.getByRole("button", { name: /Thử lại lỗi/i });
    expect(retryBtn).toBeInTheDocument();

    fireEvent.click(retryBtn);
    // After retry click, item is re-staged
    expect(screen.getByRole("button", { name: /Đọc hóa đơn \(1\)/i })).toBeInTheDocument();
  });
});

describe("ReceiptInboxScreen H06 navigation and pagination", () => {
  it("navigates to /transactions when opening a POSTED receipt (H06)", () => {
    const postedReceipt: ReceiptSummary = {
      id: "rcpt-posted-1",
      status: "POSTED",
      version: 1,
      totalAmount: null,
      currency: null,
      transactionDate: null,
      thumbnailUrl: null,
      availableActions: [],
      updatedAt: "2026-09-10T10:00:00Z",
      fileName: "posted-receipt.jpg",
      merchantName: "Coffee House",
      transactionId: "tx-coffee-999",
      createdAt: "2026-09-10T10:00:00Z",
    };

    renderLocalized(
      <>
        <ShellHeader variant="desktop" />
        <ReceiptInboxScreen initialReceipts={[postedReceipt]} />
      </>,
    );

    const postedTab = screen.getByRole("button", { name: /Đã ghi/i });
    fireEvent.click(postedTab);

    const openBtn = screen.getByRole("button", { name: "Xem giao dịch" });
    fireEvent.click(openBtn);

    expect(mockPush).toHaveBeenCalledWith("/transactions?highlight=tx-coffee-999");
  });

  it("navigates to /tools/receipt-ocr/[id] when opening a REVIEW_READY receipt", () => {
    const reviewReceipt: ReceiptSummary = {
      id: "rcpt-review-1",
      status: "REVIEW_READY",
      version: 1,
      totalAmount: null,
      currency: null,
      transactionDate: null,
      thumbnailUrl: null,
      availableActions: [],
      updatedAt: "2026-09-10T10:00:00Z",
      fileName: "review-receipt.jpg",
      merchantName: "Supermarket",
      transactionId: null,
      createdAt: "2026-09-10T10:00:00Z",
    };

    renderLocalized(<ReceiptInboxScreen initialReceipts={[reviewReceipt]} />);

    const openBtn = screen.getByRole("button", { name: "Kiểm tra" });
    fireEvent.click(openBtn);

    expect(mockPush).toHaveBeenCalledWith("/tools/receipt-ocr/rcpt-review-1");
  });
});
