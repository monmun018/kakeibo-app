import { describe, it, expect, vi } from "vitest";
import { render, screen, fireEvent, waitFor } from "@testing-library/react";
import React from "react";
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

describe("UploadStagingQueue H03 and H10 behaviors", () => {
  it("renders compact upload strip when compact is true and queue is empty (H10)", () => {
    render(<UploadStagingQueue compact={true} />);

    expect(screen.getByText("Tải lên hóa đơn mới")).toBeInTheDocument();
    expect(screen.getByText("Chọn tệp")).toBeInTheDocument();
    expect(
      screen.queryByText("Hỗ trợ JPG, PNG, WEBP, PDF (tối đa 10 MiB/file)"),
    ).not.toBeInTheDocument();
  });

  it("renders full dropzone when compact is false (H10)", () => {
    render(<UploadStagingQueue compact={false} />);

    expect(screen.getByText("Kéo thả hoặc chọn ảnh/PDF hóa đơn")).toBeInTheDocument();
    expect(screen.getByText("Hỗ trợ JPG, PNG, WEBP, PDF (tối đa 10 MiB/file)")).toBeInTheDocument();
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

    render(<UploadStagingQueue onUploadStart={onUploadStartMock} compact={false} />);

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
    const postedReceipt = {
      id: "rcpt-posted-1",
      status: "POSTED",
      receiptStatus: "POSTED",
      fileName: "posted-receipt.jpg",
      merchantName: "Coffee House",
      transactionId: "tx-coffee-999",
      createdAt: "2026-09-10T10:00:00Z",
    };

    render(<ReceiptInboxScreen initialReceipts={[postedReceipt]} />);

    const postedTab = screen.getByRole("button", { name: /Đã ghi/i });
    fireEvent.click(postedTab);

    const openBtn = screen.getByRole("button", { name: "Xem giao dịch" });
    fireEvent.click(openBtn);

    expect(mockPush).toHaveBeenCalledWith("/transactions?highlight=tx-coffee-999");
  });

  it("navigates to /tools/receipt-ocr/[id] when opening a REVIEW_READY receipt", () => {
    const reviewReceipt = {
      id: "rcpt-review-1",
      status: "REVIEW_READY",
      receiptStatus: "REVIEW_READY",
      fileName: "review-receipt.jpg",
      merchantName: "Supermarket",
      createdAt: "2026-09-10T10:00:00Z",
    };

    render(<ReceiptInboxScreen initialReceipts={[reviewReceipt]} />);

    const openBtn = screen.getByRole("button", { name: "Kiểm tra ngay" });
    fireEvent.click(openBtn);

    expect(mockPush).toHaveBeenCalledWith("/tools/receipt-ocr/rcpt-review-1");
  });
});
