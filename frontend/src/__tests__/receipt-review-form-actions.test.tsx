import { describe, it, expect, vi, beforeEach } from "vitest";
import { render, screen, fireEvent, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import React from "react";
import { ReceiptReviewForm } from "../features/receipts/components/ReceiptReviewForm";
import type { ReceiptDraft } from "../features/receipts/model";

describe("ReceiptReviewForm R01 and R02 behaviors", () => {
  const mockDraft: ReceiptDraft = {
    id: "draft-1",
    receiptId: "rcpt-1",
    version: 1,
    merchantName: "7-Eleven",
    transactionDate: "2026-09-10",
    currency: "JPY",
    totalAmount: "1200",
    accountId: "acc-1",
    categoryId: "cat-1",
    note: "Lunch",
    items: [],
    evidence: [],
    validationWarnings: [],
  };

  const mockAccounts = [{ id: "acc-1", name: "Cash Wallet", currency: "JPY" }];
  const mockCategories = [{ id: "cat-1", name: "Food" }];

  it("only offers merchant evidence when its text matches the current value", () => {
    const onFocusField = vi.fn();
    const onShowEvidence = vi.fn();
    const draft = {
      ...mockDraft,
      evidence: [
        {
          id: "merchant-1",
          fieldPath: "merchantName",
          boundingBox: { xmin: 0, ymin: 0, xmax: 200, ymax: 200 },
          extractedText: "7-Eleven",
          confidenceScore: 0.9,
        },
      ],
    };
    render(
      <ReceiptReviewForm
        draft={draft}
        accounts={mockAccounts}
        categories={mockCategories}
        onSaveDraft={vi.fn().mockResolvedValue({ version: 2 })}
        onConfirm={vi.fn()}
        onFocusField={onFocusField}
        onShowEvidence={onShowEvidence}
      />,
    );
    expect(screen.getByRole("button", { name: "See on receipt" })).toBeInTheDocument();
    fireEvent.change(screen.getByPlaceholderText("Merchant or supplier"), { target: { value: "VA" } });
    expect(screen.queryByRole("button", { name: "See on receipt" })).not.toBeInTheDocument();
    expect(onFocusField).toHaveBeenCalledWith("merchantName", "VA");
  });

  it("marks invalid required fields and clears each error after correction", () => {
    const draft = { ...mockDraft, currency: null, accountId: null, transactionDate: null, totalAmount: null };
    render(
      <ReceiptReviewForm
        draft={draft}
        accounts={mockAccounts}
        categories={mockCategories}
        onSaveDraft={vi.fn().mockResolvedValue({ version: 2 })}
        onConfirm={vi.fn()}
      />,
    );
    const currency = screen.getByRole("combobox", { name: "Currency" });
    const account = screen.getByRole("combobox", { name: "Account" });
    const date = screen.getByLabelText("Date");
    const total = screen.getByLabelText("Total");
    expect(currency).not.toHaveAttribute("aria-invalid", "true");
    fireEvent.click(screen.getByRole("button", { name: "Record expense" }));
    for (const field of [currency, account, date, total]) {
      expect(field).toHaveAttribute("aria-invalid", "true");
      expect(field.className).toContain("color-error-50");
    }
    const errorButton = screen.getByRole("button", { name: "Select currency" });
    expect(screen.queryByRole("tooltip")).not.toBeInTheDocument();
    fireEvent.mouseEnter(errorButton.parentElement!);
    expect(screen.getByRole("tooltip")).toHaveTextContent("Select currency");
    fireEvent.mouseLeave(errorButton.parentElement!);
    expect(screen.queryByRole("tooltip")).not.toBeInTheDocument();
    fireEvent.focus(errorButton);
    expect(screen.getByRole("tooltip")).toHaveTextContent("Select currency");
    fireEvent.keyDown(errorButton, { key: "Escape" });
    expect(screen.queryByRole("tooltip")).not.toBeInTheDocument();
    fireEvent.click(errorButton);
    expect(screen.getByRole("tooltip")).toHaveTextContent("Select currency");
    fireEvent.change(currency, { target: { value: "JPY" } });
    expect(currency).not.toHaveAttribute("aria-invalid", "true");
    expect(account).toHaveAttribute("aria-invalid", "true");
  });

  it("freezes all inputs and submit buttons while confirmation is in-flight (R01)", async () => {
    let resolveConfirm: () => void;
    const confirmPromise = new Promise<void>((resolve) => {
      resolveConfirm = resolve;
    });
    const onConfirmMock = vi.fn().mockReturnValue(confirmPromise);
    const onSaveDraftMock = vi.fn().mockResolvedValue({ version: 2 });

    render(
      <ReceiptReviewForm
        draft={mockDraft}
        accounts={mockAccounts}
        categories={mockCategories}
        onSaveDraft={onSaveDraftMock}
        onConfirm={onConfirmMock}
      />,
    );

    const submitBtn = screen.getByRole("button", { name: "Record expense" });
    const merchantInput = screen.getByPlaceholderText("Merchant or supplier");
    const totalInput = screen.getByPlaceholderText("0");

    expect(merchantInput).not.toBeDisabled();
    expect(totalInput).not.toBeDisabled();
    expect(submitBtn).not.toBeDisabled();

    fireEvent.click(submitBtn);

    // Immediately after click, form is submitting
    expect(submitBtn).toBeDisabled();
    expect(merchantInput).toBeDisabled();
    expect(totalInput).toBeDisabled();

    // Resolve confirmation
    resolveConfirm!();
    await waitFor(() => {
      expect(onConfirmMock).toHaveBeenCalledTimes(1);
    });
  });

  it("does not silently discard dirty state if flush fails during defer; shows retry and explicit discard (R02)", async () => {
    const onDeferMock = vi.fn();
    const onSaveDraftMock = vi.fn().mockRejectedValue(new Error("Network timeout during autosave"));

    render(
      <ReceiptReviewForm
        draft={mockDraft}
        accounts={mockAccounts}
        categories={mockCategories}
        onSaveDraft={onSaveDraftMock}
        onConfirm={vi.fn()}
        onDefer={onDeferMock}
      />,
    );

    const merchantInput = screen.getByPlaceholderText("Merchant or supplier");
    fireEvent.change(merchantInput, { target: { value: "FamilyMart Shibuya" } });

    const deferBtn = screen.getByRole("button", { name: "Review later" });
    fireEvent.click(deferBtn);

    // On failed flush, onDefer MUST NOT be called silently
    await waitFor(() => {
      expect(screen.getByText(/Could not save your changes/i)).toBeInTheDocument();
    });
    expect(onDeferMock).not.toHaveBeenCalled();

    // Explicit discard button should be rendered
    const discardBtn = screen.getByRole("button", { name: "Discard changes and leave" });
    expect(discardBtn).toBeInTheDocument();

    fireEvent.click(discardBtn);
    expect(onDeferMock).toHaveBeenCalledTimes(1);
  });

  it("requires currency to be set before confirming (R10)", () => {
    const draftWithoutCurrency: ReceiptDraft = {
      ...mockDraft,
      currency: null as any,
    };

    const onConfirm = vi.fn();
    render(
      <ReceiptReviewForm
        draft={draftWithoutCurrency}
        accounts={mockAccounts}
        categories={mockCategories}
        onSaveDraft={vi.fn()}
        onConfirm={onConfirm}
      />,
    );

    const submitBtn = screen.getByRole("button", { name: "Record expense" });
    fireEvent.click(submitBtn);
    expect(screen.getByRole("button", { name: "Select currency" })).toBeInTheDocument();
    expect(onConfirm).not.toHaveBeenCalled();
  });

  it("clean form synchronizes both fields and version when receiving new draft from server (H01)", async () => {
    const onConfirmMock = vi.fn();
    const { rerender } = render(
      <ReceiptReviewForm
        draft={mockDraft} // v1, merchant "7-Eleven", total 1200
        accounts={mockAccounts}
        categories={mockCategories}
        onSaveDraft={vi.fn()}
        onConfirm={onConfirmMock}
      />,
    );

    const updatedDraft: ReceiptDraft = {
      ...mockDraft,
      version: 2,
      merchantName: "Lawson Station",
      totalAmount: "3000",
    };

    // Server sends updated draft
    rerender(
      <ReceiptReviewForm
        draft={updatedDraft}
        accounts={mockAccounts}
        categories={mockCategories}
        onSaveDraft={vi.fn()}
        onConfirm={onConfirmMock}
      />,
    );

    // Clean form must show new values and confirm with version 2
    expect(screen.getByDisplayValue("Lawson Station")).toBeInTheDocument();
    expect(screen.getByDisplayValue("3000")).toBeInTheDocument();

    const submitBtn = screen.getByRole("button", { name: "Record expense" });
    fireEvent.click(submitBtn);

    await waitFor(() => {
      expect(onConfirmMock).toHaveBeenCalledWith(
        expect.objectContaining({
          merchantName: "Lawson Station",
          totalAmount: "3000",
        }),
        2,
      );
    });
  });

  it("dirty form retains local edits and shows conflict banner without bumping version silently (H01)", async () => {
    const onConfirmMock = vi.fn();
    const { rerender } = render(
      <ReceiptReviewForm
        draft={mockDraft} // v1, total 1200
        accounts={mockAccounts}
        categories={mockCategories}
        onSaveDraft={vi.fn().mockResolvedValue({ version: 2 })}
        onConfirm={onConfirmMock}
      />,
    );

    // User edits merchant name
    const merchantInput = screen.getByPlaceholderText("Merchant or supplier");
    fireEvent.change(merchantInput, { target: { value: "My Custom Store" } });

    // While dirty, server sends updated draft v2
    const serverDraft: ReceiptDraft = {
      ...mockDraft,
      version: 2,
      merchantName: "Remote Server Name",
      totalAmount: "5000",
    };

    rerender(
      <ReceiptReviewForm
        draft={serverDraft}
        accounts={mockAccounts}
        categories={mockCategories}
        onSaveDraft={vi.fn().mockResolvedValue({ version: 2 })}
        onConfirm={onConfirmMock}
      />,
    );

    // Local edit MUST NOT be silently overwritten
    expect(screen.getByDisplayValue("My Custom Store")).toBeInTheDocument();
    // Conflict banner and reload button must appear
    expect(screen.getByRole("button", { name: "Reload latest draft" })).toBeInTheDocument();
  });

  it("prevents scheduling invalid decimal strings like '-' to backend (H03)", async () => {
    const onSaveDraftMock = vi.fn().mockResolvedValue({ version: 2 });
    render(
      <ReceiptReviewForm
        draft={mockDraft}
        accounts={mockAccounts}
        categories={mockCategories}
        onSaveDraft={onSaveDraftMock}
        onConfirm={vi.fn()}
      />,
    );

    const totalInput = screen.getByPlaceholderText("0");
    // User types incomplete "-"
    fireEvent.change(totalInput, { target: { value: "-" } });

    // Value in input is updated for user typing experience
    expect(totalInput).toHaveValue("-");

    // Advance timers or wait
    await new Promise((r) => setTimeout(r, 100));

    // onSaveDraft should NOT have been called with "-"
    expect(onSaveDraftMock).not.toHaveBeenCalledWith(
      expect.objectContaining({ totalAmount: "-" }),
      expect.any(Number),
    );
  });
});
