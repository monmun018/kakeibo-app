import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";

const api = vi.hoisted(() => ({
  getCandidate: vi.fn(),
  patchCandidate: vi.fn(),
  candidateAction: vi.fn(),
  listAccounts: vi.fn(),
  listExpenseCategories: vi.fn(),
  mailImportErrorMessage: vi.fn((reason) => `apiErrors.codes.${reason.code}.title`),
}));
const t = (key: string, params?: Record<string, string | number>) =>
  key === "mailImportDiscard.detailDescription" ? `Discard ${params?.merchant} permanently` : key;
vi.mock("../features/mail-import/api", () => api);
vi.mock("../components/i18n-provider", () => ({ useI18n: () => ({ t }) }));
vi.mock("../components/notification-provider", () => ({ useNotification: () => ({ success: vi.fn() }) }));

import { MailCandidateDetail } from "../features/mail-import/MailCandidateDetail";

describe("Mail candidate detail", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    api.getCandidate.mockResolvedValue({
      id: "candidate-1",
      status: "PENDING_REVIEW",
      version: 3,
      amount: 100,
      transactionDate: "2026-08-09",
      merchant: "Mercari",
      accountId: "account-1",
      categoryId: null,
      note: "",
    });
    api.patchCandidate.mockRejectedValue({ code: "CONFLICT", message: "Changed elsewhere" });
    api.listAccounts.mockResolvedValue([
      { id: "account-1", name: "Wallet", currency: "JPY" },
      { id: "account-2", name: "Dollar", currency: "USD" },
    ]);
    api.listExpenseCategories.mockResolvedValue([{ id: "category-1", name: "Shopping", type: "expense" }]);
  });

  it("sends expectedVersion and keeps a stale-version recovery message inline", async () => {
    render(<MailCandidateDetail candidateId="candidate-1" />);
    await userEvent.clear(await screen.findByLabelText("mailImport.detail.merchant"));
    await userEvent.type(screen.getByLabelText("mailImport.detail.merchant"), "Updated merchant");
    await userEvent.click(screen.getByRole("button", { name: "common.saveChanges" }));
    await waitFor(() =>
      expect(api.patchCandidate).toHaveBeenCalledWith(
        "candidate-1",
        expect.objectContaining({ expectedVersion: 3, merchant: "Updated merchant" }),
      ),
    );
    expect((await screen.findByRole("alert")).textContent).toContain("apiErrors.codes.CONFLICT.title");
    expect(screen.queryByText("Changed elsewhere")).not.toBeInTheDocument();
  });

  it("uses owned JPY account and expense-category selectors before saving", async () => {
    render(<MailCandidateDetail candidateId="candidate-1" />);
    expect(await screen.findByRole("option", { name: "Wallet" })).toBeInTheDocument();
    expect(screen.queryByRole("option", { name: "Dollar" })).not.toBeInTheDocument();
    expect(screen.getByRole("option", { name: "Shopping" })).toBeInTheDocument();
    await userEvent.clear(screen.getByLabelText("mailImport.detail.amount"));
    await userEvent.type(screen.getByLabelText("mailImport.detail.amount"), "0");
    await userEvent.click(screen.getByRole("button", { name: "common.saveChanges" }));
    expect(await screen.findByText("mailImport.errors.amountInvalid")).toBeInTheDocument();
    expect(api.patchCandidate).not.toHaveBeenCalled();
  });

  it("offers deferred candidates confirm, defer, and discard actions", async () => {
    api.getCandidate.mockResolvedValue({
      id: "candidate-1",
      status: "DEFERRED",
      version: 3,
      amount: 100,
      transactionDate: "2026-08-09",
      merchant: "Mercari",
      accountId: "account-1",
      categoryId: null,
      note: "",
    });
    render(<MailCandidateDetail candidateId="candidate-1" />);
    expect(await screen.findByRole("button", { name: "mailImport.detail.confirm" })).toBeEnabled();
    expect(screen.getByRole("button", { name: "mailImport.detail.defer" })).toBeEnabled();
    expect(screen.getByRole("button", { name: "mailImport.detail.discard" })).toBeEnabled();
  });

  it("requires confirmation before permanently discarding the named candidate", async () => {
    api.candidateAction.mockResolvedValue({ status: "DISCARDED", version: 4 });
    const user = userEvent.setup();
    render(<MailCandidateDetail candidateId="candidate-1" />);

    await user.click(await screen.findByRole("button", { name: "mailImport.detail.discard" }));

    expect(screen.getByRole("dialog")).toHaveTextContent("Mercari");
    expect(api.candidateAction).not.toHaveBeenCalled();
    await user.click(screen.getByRole("button", { name: "common.cancel" }));
    expect(api.candidateAction).not.toHaveBeenCalled();

    await user.click(screen.getByRole("button", { name: "mailImport.detail.discard" }));
    await user.click(screen.getByRole("button", { name: "mailImportDiscard.confirm" }));
    await waitFor(() => expect(api.candidateAction).toHaveBeenCalledWith("candidate-1", "discard", 3));
  });
});
