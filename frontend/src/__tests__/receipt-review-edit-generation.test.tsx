import React from "react";
import { render, screen, waitFor, fireEvent } from "@testing-library/react";
import { describe, it, expect, vi, beforeEach } from "vitest";
import { ReceiptReviewForm, ReceiptReviewFormHandle } from "../features/receipts/components/ReceiptReviewForm";
import type { ReceiptDraft } from "../features/receipts/model";

describe("ReceiptReviewForm Edit Generation & Revision Tracking (C01)", () => {
  const mockDraft: ReceiptDraft = {
    id: "draft-c01",
    receiptId: "receipt-c01",
    version: 1,
    merchantName: "Seven Eleven",
    transactionDate: "2026-09-11",
    currency: "JPY",
    totalAmount: "1343",
    accountId: "acc-jpy",
    categoryId: "cat-food",
    note: "Lunch combo",
    items: [],
    evidence: [],
    validationWarnings: [],
  };

  const accounts = [{ id: "acc-jpy", name: "Cash JPY", currency: "JPY" }];
  const categories = [{ id: "cat-food", name: "Groceries" }];
  const onSaveDraft = vi.fn();
  const onConfirm = vi.fn();
  const onDefer = vi.fn();

  beforeEach(() => {
    vi.clearAllMocks();
  });

  it("clearing a nullable field (merchantName, note, totalAmount) sends null in patch", async () => {
    onSaveDraft.mockResolvedValue({ version: 2 });

    render(
      <ReceiptReviewForm
        draft={mockDraft}
        accounts={accounts}
        categories={categories}
        onSaveDraft={onSaveDraft}
        onConfirm={onConfirm}
      />
    );

    // 1. Clear merchantName
    const merchantInput = screen.getByDisplayValue("Seven Eleven");
    fireEvent.change(merchantInput, { target: { value: "" } });

    await waitFor(() => {
      expect(onSaveDraft).toHaveBeenCalledWith(
        expect.objectContaining({ merchantName: null }),
        1
      );
    });

    // 2. Clear note
    const noteInput = screen.getByDisplayValue("Lunch combo");
    fireEvent.change(noteInput, { target: { value: "" } });

    await waitFor(() => {
      expect(onSaveDraft).toHaveBeenCalledWith(
        expect.objectContaining({ note: null }),
        expect.any(Number)
      );
    });

    // 3. Clear totalAmount
    const totalInput = screen.getByDisplayValue("1343");
    fireEvent.change(totalInput, { target: { value: "" } });

    await waitFor(() => {
      expect(onSaveDraft).toHaveBeenCalledWith(
        expect.objectContaining({ totalAmount: null }),
        expect.any(Number)
      );
    });
  });

  it("entering '-' into totalAmount keeps form dirty, defers save, and blocks safeLeave", async () => {
    const ref = React.createRef<ReceiptReviewFormHandle>();

    render(
      <ReceiptReviewForm
        ref={ref}
        draft={mockDraft}
        accounts={accounts}
        categories={categories}
        onSaveDraft={onSaveDraft}
        onConfirm={onConfirm}
        onDefer={onDefer}
      />
    );

    const totalInput = screen.getByDisplayValue("1343");
    fireEvent.change(totalInput, { target: { value: "-" } });

    // isDirty is true
    expect(ref.current?.isDirty()).toBe(true);

    // safeLeave returns false because input is invalid
    const canLeave = await ref.current?.safeLeave();
    expect(canLeave).toBe(false);
    await waitFor(() => {
      expect(screen.getByText(/Dữ liệu nhập chưa hợp lệ/)).toBeInTheDocument();
    });
    expect(onSaveDraft).not.toHaveBeenCalled();

    // User can choose to discard and leave explicitly
    const discardBtn = await screen.findByRole("button", { name: /Bỏ thay đổi và rời đi/ });
    fireEvent.click(discardBtn);
    expect(onDefer).toHaveBeenCalled();
    expect(ref.current?.isDirty()).toBe(false);
  });

  it("late autosave ack from earlier revision does not clear dirty flag of newly typed input", async () => {
    const ref = React.createRef<ReceiptReviewFormHandle>();

    let resolveSave: ((val: any) => void) | null = null;
    onSaveDraft.mockImplementation(
      () =>
        new Promise((resolve) => {
          resolveSave = resolve;
        })
    );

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

    // Revision 1: Type in merchantName -> triggers autosave
    const merchantInput = screen.getByDisplayValue("Seven Eleven");
    fireEvent.change(merchantInput, { target: { value: "Seven Eleven Shibuya" } });
    expect(ref.current?.isDirty()).toBe(true);

    // Wait for debounce to trigger onSaveDraft
    await waitFor(() => {
      expect(onSaveDraft).toHaveBeenCalled();
    });

    // While save is in flight, user types Revision 2 in note
    const noteInput = screen.getByDisplayValue("Lunch combo");
    fireEvent.change(noteInput, { target: { value: "Lunch combo + Onigiri" } });
    expect(ref.current?.isDirty()).toBe(true);

    // Now resolve the in-flight save (Revision 1 ack)
    resolveSave!({ version: 2 });

    // Wait a tick for promise resolution
    await new Promise((r) => setTimeout(r, 50));

    // Form must STILL be dirty because Revision 2 was typed after Revision 1 was dispatched!
    expect(ref.current?.isDirty()).toBe(true);
  });

  it("blocks confirm when totalAmount is invalid or status is conflict", async () => {
    render(
      <ReceiptReviewForm
        draft={mockDraft}
        accounts={accounts}
        categories={categories}
        onSaveDraft={onSaveDraft}
        onConfirm={onConfirm}
      />
    );

    // Enter invalid amount
    const totalInput = screen.getByDisplayValue("1343");
    fireEvent.change(totalInput, { target: { value: "-" } });

    // Attempt to confirm
    const confirmBtn = screen.getByRole("button", { name: /Ghi chi tiêu/ });
    fireEvent.click(confirmBtn);

    expect(onConfirm).not.toHaveBeenCalled();
    expect(screen.getByText(/Dữ liệu không hợp lệ/)).toBeInTheDocument();
  });
});
