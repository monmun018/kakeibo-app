import { describe, it, expect, vi } from "vitest";
import { render, screen } from "@testing-library/react";
import React from "react";
import { ReceiptReviewForm } from "../features/receipts/components/ReceiptReviewForm";
import type { ReceiptDraft } from "../features/receipts/model";

const mockAccounts = [{ id: "acc-1", name: "Cash Wallet", currency: "JPY" }];
const mockCategories = [{ id: "cat-1", name: "Food" }];

/** Base draft with JPY currency and no evidence */
const baseDraft: ReceiptDraft = {
  id: "draft-jp-1",
  receiptId: "rcpt-jp-1",
  version: 1,
  merchantName: "セブンイレブン",
  transactionDate: "2026-09-14",
  currency: "JPY",
  totalAmount: "980",
  accountId: "acc-1",
  categoryId: "cat-1",
  note: null,
  items: [],
  evidence: [],
  validationWarnings: [],
};

describe("ReceiptReviewForm — JP warning banner rendering", () => {
  it("renders UNSUPPORTED_LOCALE banner when warning is present, no retry shown", () => {
    const draft: ReceiptDraft = {
      ...baseDraft,
      validationWarnings: ["UNSUPPORTED_LOCALE"],
    };

    render(
      <ReceiptReviewForm
        draft={draft}
        accounts={mockAccounts}
        categories={mockCategories}
        onSaveDraft={vi.fn().mockResolvedValue({ version: 1 })}
        onConfirm={vi.fn()}
      />,
    );

    // UNSUPPORTED_LOCALE banner must appear
    expect(
      screen.getByText(/not in a supported format/i),
    ).toBeInTheDocument();

    // No retry button must be rendered for this warning type
    expect(screen.queryByRole("button", { name: /retry/i })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /thử lại ocr/i })).not.toBeInTheDocument();
  });

  it("renders NEEDS_REVIEW amber notice when warning is present", () => {
    const draft: ReceiptDraft = {
      ...baseDraft,
      validationWarnings: ["NEEDS_REVIEW"],
    };

    render(
      <ReceiptReviewForm
        draft={draft}
        accounts={mockAccounts}
        categories={mockCategories}
        onSaveDraft={vi.fn().mockResolvedValue({ version: 1 })}
        onConfirm={vi.fn()}
      />,
    );

    expect(
      screen.getByText(/low confidence extraction/i),
    ).toBeInTheDocument();
  });

  it("renders MULTI_PAGE_UNSUPPORTED notice when warning is present", () => {
    const draft: ReceiptDraft = {
      ...baseDraft,
      validationWarnings: ["MULTI_PAGE_UNSUPPORTED"],
    };

    render(
      <ReceiptReviewForm
        draft={draft}
        accounts={mockAccounts}
        categories={mockCategories}
        onSaveDraft={vi.fn().mockResolvedValue({ version: 1 })}
        onConfirm={vi.fn()}
      />,
    );

    expect(
      screen.getByText(/multi-page receipts are not supported/i),
    ).toBeInTheDocument();
  });

  it("shows currency-defaulted provenance note when currency is JPY and no currency evidence exists", () => {
    const draft: ReceiptDraft = {
      ...baseDraft,
      currency: "JPY",
      // evidence array has no item with fieldPath === "currency"
      evidence: [
        {
          id: "ev-1",
          fieldPath: "totalAmount",
          boundingBox: null,
          extractedText: "980",
          confidenceScore: 0.92,
        },
      ],
      validationWarnings: [],
    };

    render(
      <ReceiptReviewForm
        draft={draft}
        accounts={mockAccounts}
        categories={mockCategories}
        onSaveDraft={vi.fn().mockResolvedValue({ version: 1 })}
        onConfirm={vi.fn()}
      />,
    );

    expect(
      screen.getByText(/currency set to jpy by default/i),
    ).toBeInTheDocument();
  });

  it("does NOT show currency-defaulted note when currency evidence exists", () => {
    const draft: ReceiptDraft = {
      ...baseDraft,
      currency: "JPY",
      evidence: [
        {
          id: "ev-currency",
          fieldPath: "currency",
          boundingBox: null,
          extractedText: "JPY",
          confidenceScore: 0.99,
        },
      ],
      validationWarnings: [],
    };

    render(
      <ReceiptReviewForm
        draft={draft}
        accounts={mockAccounts}
        categories={mockCategories}
        onSaveDraft={vi.fn().mockResolvedValue({ version: 1 })}
        onConfirm={vi.fn()}
      />,
    );

    expect(
      screen.queryByText(/currency set to jpy by default/i),
    ).not.toBeInTheDocument();
  });

  it("does NOT show currency-defaulted note when currency is not JPY", () => {
    const draft: ReceiptDraft = {
      ...baseDraft,
      currency: "VND",
      evidence: [],
      validationWarnings: [],
    };

    render(
      <ReceiptReviewForm
        draft={draft}
        accounts={[{ id: "acc-2", name: "VND Wallet", currency: "VND" }]}
        categories={mockCategories}
        onSaveDraft={vi.fn().mockResolvedValue({ version: 1 })}
        onConfirm={vi.fn()}
      />,
    );

    expect(
      screen.queryByText(/currency set to jpy by default/i),
    ).not.toBeInTheDocument();
  });
});
