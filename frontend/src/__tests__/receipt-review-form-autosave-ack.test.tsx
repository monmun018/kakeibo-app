import React from "react";
import { render, screen, waitFor, act } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, it, expect, vi, beforeEach } from "vitest";
import { ReceiptReviewForm, ReceiptReviewFormHandle } from "../features/receipts/components/ReceiptReviewForm";
import type { ReceiptDraft } from "../features/receipts/model";

describe("ReceiptReviewForm B01 & B02 fixes", () => {
  const mockDraft: ReceiptDraft = {
    id: "draft-1",
    receiptId: "r-1",
    version: 1,
    merchantName: "Store",
    transactionDate: "2023-01-01",
    currency: "USD",
    totalAmount: "10",
    accountId: "acc-1",
    categoryId: "cat-1",
    note: "",
    items: [],
    evidence: [],
    validationWarnings: [],
  };

  const accounts = [{ id: "acc-1", name: "Account 1", currency: "USD" }];
  const categories = [{ id: "cat-1", name: "Category 1" }];
  const onSaveDraft = vi.fn();
  const onConfirm = vi.fn();

  beforeEach(() => {
    vi.clearAllMocks();
  });

  it("resets dirty and version on autosave ack (no conflict banner)", async () => {
    const user = userEvent.setup();
    const ref = React.createRef<ReceiptReviewFormHandle>();
    
    // Mock successful autosave
    onSaveDraft.mockResolvedValueOnce({ version: 2 });

    const { rerender } = render(
      <ReceiptReviewForm
        ref={ref}
        draft={mockDraft}
        accounts={accounts}
        categories={categories}
        onSaveDraft={onSaveDraft}
        onConfirm={onConfirm}
      />
    );

    // Type in merchantName
    const input = screen.getByDisplayValue("Store");
    const { fireEvent } = await import("@testing-library/react");
    fireEvent.change(input, { target: { value: "New Store" } });

    expect(ref.current?.isDirty()).toBe(true);

    // Wait for debounce and autosave
    await waitFor(() => {
      expect(onSaveDraft).toHaveBeenCalled();
    });

    // Since autosave resolves with version 2, status becomes SAVED, and handleAutosaveAck sets isDirty=false
    await waitFor(() => {
      expect(ref.current?.isDirty()).toBe(false);
    });

    // If we re-render with the new version from the server, no conflict should appear
    rerender(
      <ReceiptReviewForm
        ref={ref}
        draft={{ ...mockDraft, version: 2, merchantName: "New Store" }}
        accounts={accounts}
        categories={categories}
        onSaveDraft={onSaveDraft}
        onConfirm={onConfirm}
      />
    );

    expect(screen.queryByText(/Hóa đơn đã được cập nhật ở nơi khác/)).not.toBeInTheDocument();
  });

  it("shows conflict banner when receiving remote draft with higher version while form is dirty", async () => {
    const ref = React.createRef<ReceiptReviewFormHandle>();
    const pendingSave = vi.fn().mockImplementation(() => new Promise(() => {}));

    const { rerender } = render(
      <ReceiptReviewForm
        ref={ref}
        draft={mockDraft}
        accounts={accounts}
        categories={categories}
        onSaveDraft={pendingSave}
        onConfirm={onConfirm}
      />
    );

    const input = screen.getByDisplayValue("Store");
    const { fireEvent } = await import("@testing-library/react");
    fireEvent.change(input, { target: { value: "Dirty Value" } });

    expect(ref.current?.isDirty()).toBe(true);

    rerender(
      <ReceiptReviewForm
        ref={ref}
        draft={{ ...mockDraft, version: 2, merchantName: "Server Store" }}
        accounts={accounts}
        categories={categories}
        onSaveDraft={onSaveDraft}
        onConfirm={onConfirm}
      />
    );

    await waitFor(() => {
      expect(screen.getByText(/Hóa đơn đã được cập nhật ở nơi khác/)).toBeInTheDocument();
    });
  });

  it('entering "-" into totalAmount marks dirty, defers save, and blocks safeLeave to prevent silent loss', async () => {
    const ref = React.createRef<ReceiptReviewFormHandle>();

    render(
      <ReceiptReviewForm
        ref={ref}
        draft={mockDraft}
        accounts={accounts}
        categories={categories}
        onSaveDraft={onSaveDraft}
        onConfirm={onConfirm}
      />
    );

    const input = screen.getByDisplayValue("10");
    const { fireEvent } = await import("@testing-library/react");
    fireEvent.change(input, { target: { value: "-" } });

    expect(ref.current?.isDirty()).toBe(true);

    const canLeave = await ref.current?.safeLeave();
    expect(canLeave).toBe(false);
    await waitFor(() => {
      expect(screen.getByText(/Dữ liệu nhập chưa hợp lệ/)).toBeInTheDocument();
    });
    expect(onSaveDraft).not.toHaveBeenCalled();
  });
});

