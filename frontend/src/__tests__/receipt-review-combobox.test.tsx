import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import { I18nProvider } from "../components/i18n-provider";
import { ReceiptReviewForm } from "../features/receipts/components/ReceiptReviewForm";
import type { ReceiptDraft, ReceiptEvidenceItem } from "../features/receipts/model";

function evidenceItem(
  id: string,
  fieldPath: string,
  extractedText: string,
  ymin: number,
  confidenceScore?: number,
): ReceiptEvidenceItem {
  return {
    id,
    fieldPath,
    pageNumber: 1,
    boundingBox: { ymin, xmin: 100, ymax: ymin + 30, xmax: 850 },
    extractedText,
    confidenceScore: confidenceScore ?? null,
  };
}

function makeDraft(evidence: ReceiptEvidenceItem[]): ReceiptDraft {
  return {
    id: "draft-1",
    receiptId: "rc-1",
    version: 1,
    merchantName: "RR 領収書",
    transactionDate: "2026-11-25",
    currency: "JPY",
    totalAmount: "735",
    accountId: "acc-1",
    categoryId: "cat-1",
    note: "",
    items: [],
    evidence,
    validationWarnings: [],
  };
}

describe("ReceiptReviewForm floating candidate combobox & date grounding", () => {
  it("opens floating merchant listbox on focus, previews bbox on hover, selects & closes immediately", async () => {
    const onSaveDraft = vi.fn().mockResolvedValue({ version: 2 });
    const onPreviewEvidence = vi.fn();
    const ev1 = evidenceItem("m1", "merchantName", "サクラドラッグ駅前店", 180, 0.96);
    const ev2 = evidenceItem("m2", "merchantName", "サクラドラッグ", 120, 0.93);

    render(
      <ReceiptReviewForm
        draft={makeDraft([ev1, ev2])}
        accounts={[{ id: "acc-1", name: "Cash", currency: "JPY" }]}
        categories={[{ id: "cat-1", name: "Groceries" }]}
        onSaveDraft={onSaveDraft}
        onConfirm={vi.fn()}
        onShowEvidence={vi.fn()}
        onPreviewEvidence={onPreviewEvidence}
      />,
      { wrapper: I18nProvider },
    );

    const input = screen.getByLabelText("Merchant") as HTMLInputElement;
    fireEvent.focus(input);

    const listbox = await screen.findByRole("listbox", { name: "Merchant" });
    expect(listbox).toBeInTheDocument();

    const firstOption = screen.getByRole("button", { name: /サクラドラッグ駅前店/ });
    fireEvent.mouseEnter(firstOption);
    expect(onPreviewEvidence).toHaveBeenCalledWith(ev1);

    fireEvent.mouseDown(firstOption);
    expect(input.value).toBe("サクラドラッグ駅前店");
    expect(screen.queryByRole("listbox", { name: "Merchant" })).not.toBeInTheDocument();
    expect(onPreviewEvidence).toHaveBeenLastCalledWith(null);

    await waitFor(() => {
      expect(onSaveDraft).toHaveBeenCalledWith(
        expect.objectContaining({ merchantName: "サクラドラッグ駅前店" }),
        1,
      );
    });
  });

  it("supports keyboard navigation (ArrowDown, Enter, Escape) and clear button", async () => {
    const onPreviewEvidence = vi.fn();
    const ev1 = evidenceItem("m1", "merchantName", "サクラドラッグ駅前店", 180, 0.96);
    const ev2 = evidenceItem("m2", "merchantName", "みどりマート", 220, 0.9);

    render(
      <ReceiptReviewForm
        draft={makeDraft([ev1, ev2])}
        accounts={[{ id: "acc-1", name: "Cash", currency: "JPY" }]}
        categories={[{ id: "cat-1", name: "Groceries" }]}
        onSaveDraft={vi.fn().mockResolvedValue({ version: 2 })}
        onConfirm={vi.fn()}
        onShowEvidence={vi.fn()}
        onPreviewEvidence={onPreviewEvidence}
      />,
      { wrapper: I18nProvider },
    );

    const input = screen.getByLabelText("Merchant") as HTMLInputElement;
    fireEvent.focus(input);
    expect(screen.getByRole("listbox", { name: "Merchant" })).toBeInTheDocument();

    fireEvent.keyDown(input, { key: "ArrowDown" });
    expect(onPreviewEvidence).toHaveBeenCalledWith(ev1);
    fireEvent.keyDown(input, { key: "Enter" });
    expect(input.value).toBe("サクラドラッグ駅前店");
    expect(screen.queryByRole("listbox", { name: "Merchant" })).not.toBeInTheDocument();

    fireEvent.focus(input);
    fireEvent.mouseDown(screen.getByRole("button", { name: "Clear merchant" }));
    expect(input.value).toBe("");
    fireEvent.keyDown(input, { key: "Escape" });
    expect(screen.queryByRole("listbox", { name: "Merchant" })).not.toBeInTheDocument();
  });

  it("hides date evidence button for mismatched receipt number and shows it for valid date", () => {
    const noisy = evidenceItem("d1", "transactionDate", "レシートNo:0029-02-8031-00009922", 520, 0.95);
    const { rerender } = render(
      <ReceiptReviewForm
        draft={makeDraft([noisy])}
        accounts={[{ id: "acc-1", name: "Cash", currency: "JPY" }]}
        categories={[{ id: "cat-1", name: "Groceries" }]}
        onSaveDraft={vi.fn().mockResolvedValue({ version: 2 })}
        onConfirm={vi.fn()}
        onShowEvidence={vi.fn()}
      />,
      { wrapper: I18nProvider },
    );
    expect(screen.queryByRole("button", { name: "See on receipt" })).not.toBeInTheDocument();

    const valid = evidenceItem("d2", "transactionDate", "2026年 11月 25日 (水) 11:36TM", 480, 0.95);
    rerender(
      <ReceiptReviewForm
        draft={makeDraft([valid])}
        accounts={[{ id: "acc-1", name: "Cash", currency: "JPY" }]}
        categories={[{ id: "cat-1", name: "Groceries" }]}
        onSaveDraft={vi.fn().mockResolvedValue({ version: 2 })}
        onConfirm={vi.fn()}
        onShowEvidence={vi.fn()}
      />,
    );
    expect(screen.getByRole("button", { name: "See on receipt" })).toBeInTheDocument();
  });

  it("opens floating date candidate popover when 2+ valid dates exist", async () => {
    const d1 = evidenceItem("d1", "transactionDate", "2026年 11月 25日 (水) 18:42", 420);
    const d2 = evidenceItem("d2", "transactionDate", "返品期限 2026/12/02 まで", 820);

    render(
      <ReceiptReviewForm
        draft={makeDraft([d1, d2])}
        accounts={[{ id: "acc-1", name: "Cash", currency: "JPY" }]}
        categories={[{ id: "cat-1", name: "Groceries" }]}
        onSaveDraft={vi.fn().mockResolvedValue({ version: 2 })}
        onConfirm={vi.fn()}
        onShowEvidence={vi.fn()}
      />,
      { wrapper: I18nProvider },
    );

    const dateInput = screen.getByLabelText("Date") as HTMLInputElement;
    fireEvent.focus(dateInput);
    expect(screen.getByRole("listbox", { name: "Detected dates" })).toBeInTheDocument();

    fireEvent.mouseDown(screen.getByRole("option", { name: /2026-12-02/ }));
    expect(dateInput.value).toBe("2026-12-02");
    expect(screen.queryByRole("listbox", { name: "Detected dates" })).not.toBeInTheDocument();
  });
});
